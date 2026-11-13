package com.tdy.batch;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.core.annotation.Order;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import com.tdy.domain.incident.mapper.IncidentMapper;
import com.tdy.domain.incident.model.Incident;
import com.tdy.domain.incident.service.IncidentImpactService;
import com.tdy.domain.incident.source.IncidentSource;
import com.tdy.global.common.TimeUtil;

/**
 * 이례상황 수집 배치 (FR-11). 기동 직후(마스터·데모 데이터 다음) + 매시 5분 + 07:45 (SPATIC 집회 글이 07:30 쯤 올라오므로).
 *  1) 사용 가능한 모든 IncidentSource(SPATIC / ITS …)에서 오늘 목록을 받아
 *  2) (source, source_ref) 기준으로 upsert 하고
 *  3) IncidentImpactService.recompute() 로 영향 노선(incident_routes)을 다시 계산한다.
 *  4) 끝난 지 7일 넘은 이례상황은 지운다.
 * 원천 하나가 실패해도 나머지는 계속 진행한다.
 */
@Component
public class IncidentCollectJob {

    private static final Logger log = LoggerFactory.getLogger(IncidentCollectJob.class);

    private final List<IncidentSource> sources;
    private final IncidentMapper incidentMapper;
    private final IncidentImpactService impactService;

    public IncidentCollectJob(List<IncidentSource> sources, IncidentMapper incidentMapper, IncidentImpactService impactService) {
        this.sources = sources;
        this.incidentMapper = incidentMapper;
        this.impactService = impactService;
    }

    @EventListener(ApplicationReadyEvent.class)
    @Order(3) // MasterDataLoader(1) → DemoDataInitializer(2) → 여기 → RouteSyncJob(10)
    public void onStartup() {
        try {
            run();
        } catch (Exception e) {
            log.error("[이례상황] 기동 시 수집 실패 (서버는 계속 뜸)", e);
        }
    }

    @Scheduled(cron = "0 45 7 * * *", zone = "Asia/Seoul")
    public void morning() { hourly(); }

    @Scheduled(cron = "0 5 * * * *", zone = "Asia/Seoul")
    public void hourly() {
        try {
            run();
        } catch (Exception e) {
            log.error("[이례상황] 정기 수집 실패", e);
        }
    }

    public void run() {
        LocalDate today = TimeUtil.today();
        int saved = 0;
        for (IncidentSource src : sources) {
            if (!src.enabled()) {
                log.debug("[이례상황] {} 비활성 — 건너뜀", src.sourceCode());
                continue;
            }
            List<Incident> list;
            try {
                list = src.fetch(today);
            } catch (Exception e) {
                log.warn("[이례상황] {} 수집 실패: {}", src.sourceCode(), e.toString());
                continue;
            }
            for (Incident i : list) {
                try {
                    if (i.getSource() == null) i.setSource(src.sourceCode());
                    if (i.getSourceRef() == null || i.getSourceRef().isBlank()) {
                        // 중복 방지 키가 없으면 제목+시작시각으로 만든다
                        i.setSourceRef((i.getTitle() + ":" + i.getStartsAt()));
                    }
                    incidentMapper.upsert(i);
                    saved++;
                } catch (Exception e) {
                    log.warn("[이례상황] 저장 실패 '{}': {}", i.getTitle(), e.toString());
                }
            }
            log.info("[이례상황] {} → {}건", src.sourceCode(), list.size());
        }
        try {
            int removed = incidentMapper.deleteEndedBefore(OffsetDateTime.now().minusDays(7));
            if (removed > 0) log.info("[이례상황] 오래된 {}건 삭제", removed);
        } catch (Exception e) {
            log.debug("[이례상황] 정리 실패: {}", e.toString());
        }
        impactService.recompute();
        log.info("[이례상황] 수집 완료 — 저장 {}건", saved);
    }
}
