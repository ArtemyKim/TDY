package com.tdy.batch;

import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.TimeUnit;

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
import com.tdy.domain.incident.topis.TopisAcc;
import com.tdy.domain.incident.topis.TopisAccClient;
import com.tdy.domain.incident.topis.TopisAccMapper;
import com.tdy.domain.incident.topis.TopisAccParser;
import com.tdy.global.config.TdyProperties;

/**
 * 서울시 실시간 돌발정보(TOPIS) 수집 — 서버 기동 직후 1회 + tdy.incident.topis-poll-minutes(기본 5분)마다.
 *  1) AccInfo 전체 목록을 받아 topis_accidents 에 upsert (원본 보관: 코드·링크ID·EPSG:5181 좌표·원문)
 *  2) 목록에서 사라진 돌발 → topis_accidents.cleared_at 기록, incidents.ends_at 을 지금으로 당김 (조기 해제 반영)
 *  3) 좌표가 있는 것은 incidents(source TOPIS, source_ref acc-<id>) 로 upsert → 지도·영향 노선에 바로 나타남
 *  4) 새로 생긴 돌발만 영향 노선을 계산 (5분마다 전체 재계산은 무거우므로). 전체 재계산은 매시 IncidentCollectJob 이 함
 * 키(tdy.incident.topis-key)가 없으면 아무것도 하지 않는다. 호출이 실패하면 이번 회차는 건너뛰고 기존 데이터는 그대로 둔다.
 */
@Component
public class TopisAccCollectJob {

    private static final Logger log = LoggerFactory.getLogger(TopisAccCollectJob.class);

    private final TdyProperties props;
    private final TopisAccClient client;
    private final TopisAccMapper accMapper;
    private final IncidentMapper incidentMapper;
    private final IncidentImpactService impactService;

    public TopisAccCollectJob(TdyProperties props, TopisAccClient client, TopisAccMapper accMapper,
                              IncidentMapper incidentMapper, IncidentImpactService impactService) {
        this.props = props;
        this.client = client;
        this.accMapper = accMapper;
        this.incidentMapper = incidentMapper;
        this.impactService = impactService;
    }

    @EventListener(ApplicationReadyEvent.class)
    @Order(4) // IncidentCollectJob(3) 다음
    public void onStartup() {
        if (!client.enabled()) {
            log.info("[TOPIS] 열린데이터광장 키(tdy.incident.topis-key)가 없어 실시간 돌발정보 수집을 하지 않습니다");
            return;
        }
        safeRun();
    }

    @Scheduled(fixedDelayString = "${tdy.incident.topis-poll-minutes:5}",
               initialDelayString = "${tdy.incident.topis-poll-minutes:5}", timeUnit = TimeUnit.MINUTES)
    public void poll() {
        if (client.enabled()) safeRun();
    }

    private void safeRun() {
        try {
            run();
        } catch (Exception e) {
            log.warn("[TOPIS] 수집 실패 — 이번 회차 건너뜀, 기존 데이터 유지: {}", e.getMessage());
        }
    }

    public synchronized void run() {
        List<TopisAcc> list = client.fetchAll();     // 실패 시 예외 → 아래로 내려가지 않음
        OffsetDateTime now = OffsetDateTime.now();
        int radius = props.getIncident().getTopisRadiusM();

        Set<String> ids = new HashSet<>();
        Set<String> refs = new HashSet<>();
        List<Incident> fresh = new ArrayList<>();
        int saved = 0, noLoc = 0;
        for (TopisAcc a : list) {
            ids.add(a.getAccId());
            try {
                accMapper.upsert(a);
            } catch (Exception e) {
                log.warn("[TOPIS] 원본 저장 실패 acc_id={}: {}", a.getAccId(), e.toString());
            }
            Incident inc = TopisAccParser.toIncident(a, radius);
            if (inc == null) { noLoc++; continue; }
            refs.add(inc.getSourceRef());
            try {
                boolean isNew = incidentMapper.findIdBySourceRef("TOPIS", inc.getSourceRef()) == null;
                incidentMapper.upsert(inc);
                if (isNew) fresh.add(inc);
                saved++;
            } catch (Exception e) {
                log.warn("[TOPIS] incidents 저장 실패 '{}': {}", inc.getTitle(), e.toString());
            }
        }
        int cleared = accMapper.markCleared(ids, now);
        int closed = incidentMapper.closeMissing("TOPIS", refs, now);
        for (Incident inc : fresh) {
            try {
                if (inc.getId() == null) inc.setId(incidentMapper.findIdBySourceRef("TOPIS", inc.getSourceRef()));
                if (inc.getId() != null) impactService.recomputeOne(inc);
            } catch (Exception e) {
                log.warn("[TOPIS] 영향 노선 계산 실패 '{}': {}", inc.getTitle(), e.toString());
            }
        }
        log.info("[TOPIS] 돌발 {}건 (좌표 없음 {}) — 신규 {}, 해제 {}, 지도 반영 {}건", list.size(), noLoc, fresh.size(), cleared, saved);
        if (closed != cleared) log.debug("[TOPIS] incidents 종료 처리 {}건", closed);
    }
}
