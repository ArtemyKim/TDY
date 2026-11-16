package com.tdy.batch;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.core.annotation.Order;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import com.tdy.domain.incident.citydata.CitydataClient;
import com.tdy.domain.incident.citydata.CitydataParser;
import com.tdy.domain.incident.mapper.IncidentMapper;
import com.tdy.domain.incident.model.Incident;
import com.tdy.domain.incident.service.IncidentImpactService;
import com.tdy.global.common.TimeUtil;
import com.tdy.global.config.TdyProperties;

/**
 * 서울시 실시간 도시데이터 → 인파 이례상황 (FR-11 확장) — 서버 기동 직후 1회 + tdy.incident.citydata-poll-minutes(기본 30분)마다.
 *
 * 어떤 장소를 도나
 *  - 기본: 장소 코드 POI001 ~ POI{citydata-max-code} 를 차례로 조회 → 서울시 주요 장소 121곳 전체 (이름 목록이 없어도 됨).
 *    두 회차 연속으로 읽히지 않은 번호는 "없는 번호"로 보고 그날은 다시 묻지 않는다 (다음 날 다시 확인 — 장소가 추가될 수 있어서).
 *  - citydata-places 에 이름을 넣으면 그 장소들만 조회.
 *
 * 한 바퀴에서 하는 일
 *  1) 장소를 하나씩 조회 (장소당 1회 호출)
 *  2) "약간 붐빔" 이상인 곳(tdy.incident.citydata-min-level, 4 로 두면 "붐빔"만)을 incidents(kind CROWD, source CITYDATA,
 *     source_ref area-<코드 또는 이름>)로 upsert. 도로가 서행·정체면 "… + 지연 가능" (CitydataParser)
 *  3) 이번 회차에 그 기준에 못 미치는 곳은 종료 처리 → 지도·칩에서 사라짐
 *  4) 반영한 장소의 영향 노선을 다시 계산
 *
 * 안전장치
 *  - 조회가 실패한 장소는 "모름"으로 두고 종료하지 않는다 (일시 오류로 깜빡이지 않게). 연속 8번 실패하면 그 회차를 멈춘다.
 *  - citydata-daily-max-calls 가 0 보다 크면, 남은 호출 수로 한 바퀴를 다 돌 수 없을 때 그 회차를 통째로 쉰다
 *    (일부 장소만 갱신되어 지도가 어긋나지 않게). 호출 수는 서버 메모리에서 세므로 서버를 다시 켜면 0부터 센다.
 *  - 한 바퀴가 1~2분 걸리므로 기동 때는 별도 스레드에서 돈다 (서버 시작·다른 작업을 막지 않음). 앞 회차가 안 끝났으면 건너뛴다.
 * 키가 없거나 citydata-enabled=false 면 아무것도 하지 않는다.
 */
@Component
public class CitydataCollectJob {

    private static final Logger log = LoggerFactory.getLogger(CitydataCollectJob.class);
    private static final String SOURCE = "CITYDATA";
    private static final int MAX_CONSECUTIVE_FAILS = 8;
    private static final long GAP_MS = 120; // 호출 사이 간격 (서버 예의)
    private static final int ABSENT_AFTER_MISSES = 2; // 이 횟수만큼 연속으로 안 읽히면 없는 번호로 본다

    private final TdyProperties props;
    private final CitydataClient client;
    private final IncidentMapper incidentMapper;
    private final IncidentImpactService impactService;

    private final AtomicBoolean running = new AtomicBoolean(false);
    /** 오늘 "없는 장소 코드"로 확인된 것 — 다시 묻지 않는다 */
    private final Set<String> absentToday = new HashSet<>();
    /** 코드별 연속으로 읽히지 않은 횟수 */
    private final Map<String, Integer> misses = new HashMap<>();
    private LocalDate countedOn;
    private int callsToday;
    private boolean capWarned; // 상한 안내는 하루 한 번만

    public CitydataCollectJob(TdyProperties props, CitydataClient client, IncidentMapper incidentMapper,
                              IncidentImpactService impactService) {
        this.props = props;
        this.client = client;
        this.incidentMapper = incidentMapper;
        this.impactService = impactService;
    }

    @EventListener(ApplicationReadyEvent.class)
    @Order(5) // TOPIS(4) 다음
    public void onStartup() {
        if (!client.enabled()) {
            log.info("[도시데이터] 서울 열린데이터광장 키(citydata-key 또는 topis-key)가 없거나 꺼져 있어 인파 수집을 하지 않습니다");
            return;
        }
        Thread t = new Thread(this::safeRun, "citydata-startup");
        t.setDaemon(true);
        t.start();
    }

    @Scheduled(fixedDelayString = "${tdy.incident.citydata-poll-minutes:30}",
               initialDelayString = "${tdy.incident.citydata-poll-minutes:30}", timeUnit = TimeUnit.MINUTES)
    public void poll() {
        if (client.enabled()) safeRun();
    }

    private void safeRun() {
        if (!running.compareAndSet(false, true)) {
            log.debug("[도시데이터] 앞 회차가 아직 도는 중 — 이번 회차 건너뜀");
            return;
        }
        try {
            run();
        } catch (Exception e) {
            log.warn("[도시데이터] 수집 실패 — 이번 회차 건너뜀: {}", e.getMessage());
        } finally {
            running.set(false);
        }
    }

    /** 이번 회차에 조회할 장소 (코드 또는 이름) */
    private List<String> targets() {
        TdyProperties.Incident cfg = props.getIncident();
        List<String> names = cfg.getCitydataPlaces();
        List<String> out = new ArrayList<>();
        if (names != null && !names.isEmpty()) {
            for (String n : names) if (n != null && !n.isBlank()) out.add(n.trim());
            return out;
        }
        for (int i = 1; i <= Math.max(1, cfg.getCitydataMaxCode()); i++) {
            String code = String.format("POI%03d", i);
            if (!absentToday.contains(code)) out.add(code);
        }
        return out;
    }

    void run() {
        TdyProperties.Incident cfg = props.getIncident();
        LocalDate today = TimeUtil.today();
        if (!today.equals(countedOn)) { // 날짜가 바뀌면 호출 수·"없는 코드" 기록을 새로
            countedOn = today;
            callsToday = 0;
            absentToday.clear();
            misses.clear();
            capWarned = false;
        }
        List<String> targets = targets();
        if (targets.isEmpty()) return;
        int dailyMax = cfg.getCitydataDailyMaxCalls();
        if (dailyMax > 0 && callsToday + targets.size() > dailyMax) { // 한 바퀴를 다 못 돌면 쉰다 — 기존 인파는 끝나는 시각까지만 남는다
            if (!capWarned) log.warn("[도시데이터] 하루 호출 상한({})까지 {}회 남아 한 바퀴({}곳)를 돌 수 없습니다 — 내일 다시 조회합니다",
                    dailyMax, Math.max(0, dailyMax - callsToday), targets.size());
            capWarned = true;
            return;
        }

        OffsetDateTime now = OffsetDateTime.now();
        // 다음 회차를 놓쳐도 잠시 유지되게: 지금 + 간격 2배. 다음 회차에 붐빔이 아니면 바로 종료된다
        OffsetDateTime until = now.plusMinutes(Math.max(5, cfg.getCitydataPollMinutes()) * 2L);

        Set<String> keepRefs = new HashSet<>();   // 이번 회차에 유지할 source_ref (붐빔 + 조회 못 한 곳)
        List<Incident> saved = new ArrayList<>();
        List<String> unreadable = new ArrayList<>();
        List<String> busyNames = new ArrayList<>();
        int read = 0, busy = 0, mild = 0, delay = 0, failed = 0, consecutiveFails = 0, skipped = 0;
        int minLevel = Math.min(4, Math.max(3, cfg.getCitydataMinLevel())); // 3 = 약간 붐빔부터, 4 = 붐빔만 (그 밖의 값은 이 범위로 맞춘다)

        for (int idx = 0; idx < targets.size(); idx++) {
            String target = targets.get(idx);
            String ref = "area-" + target;
            if (consecutiveFails >= MAX_CONSECUTIVE_FAILS) { // 남은 장소는 조회하지 않고 기존 상태 유지
                keepRefs.add(ref);
                skipped++;
                continue;
            }
            CitydataParser.Snapshot s;
            try {
                callsToday++;
                s = CitydataParser.parse(client.fetch(target));
                consecutiveFails = 0;
            } catch (Exception e) {
                failed++;
                consecutiveFails++;
                keepRefs.add(ref);
                log.debug("[도시데이터] '{}' 조회 실패: {}", target, e.getMessage());
                continue;
            } finally {
                pause();
            }
            if (s.areaName() == null || s.level() == 0) {
                unreadable.add(target + "(" + s.resultCode() + ")");
                keepRefs.add(ref);
                continue;
            }
            read++;
            misses.remove(target);
            int stage = s.stage(minLevel);
            if (stage == 0) continue; // 혼잡 아님 → keepRefs 에 안 넣음 → 아래에서 종료 처리

            OffsetDateTime start = incidentMapper.findActiveStartsAt(SOURCE, ref, now);
            Incident inc = CitydataParser.toIncident(s, start != null ? start : now, until,
                    cfg.getCitydataMinRadiusM(), cfg.getCitydataMaxRadiusM(), minLevel);
            if (inc == null) {
                log.debug("[도시데이터] '{}' 혼잡하지만 정류장 좌표가 없어 지도에 올리지 않습니다", s.areaName());
                continue;
            }
            inc.setSourceRef(ref); // 조회에 쓴 코드(이름) 기준으로 고정 — 회차마다 같은 행을 갱신
            keepRefs.add(ref);
            try {
                incidentMapper.upsert(inc);
                if (inc.getId() == null) inc.setId(incidentMapper.findIdBySourceRef(SOURCE, ref));
                saved.add(inc);
                busy++;
                if (s.mild()) mild++;
                if (stage == 2) delay++;
                if (!s.mild()) busyNames.add(s.areaName() + (stage == 2 ? "(지연 가능)" : "")); // 로그의 이름 목록은 "붐빔"만 (약간 붐빔은 수십 곳이라 개수만)
            } catch (Exception e) {
                log.warn("[도시데이터] incidents 저장 실패 '{}': {}", s.areaName(), e.toString());
            }
        }

        // 읽지 못한 응답: 다른 장소는 읽혔는데 두 회차 연속 안 읽히면 "없는 번호"로 보고 오늘은 다시 묻지 않는다. 하나도 못 읽었으면 키·형식 문제
        boolean byCode = cfg.getCitydataPlaces() == null || cfg.getCitydataPlaces().isEmpty();
        if (read > 0 && byCode) {
            for (String u : unreadable) {
                String code = u.substring(0, u.indexOf('('));
                if (misses.merge(code, 1, Integer::sum) >= ABSENT_AFTER_MISSES) absentToday.add(code);
            }
        } else if (read > 0 && !unreadable.isEmpty()) {
            log.warn("[도시데이터] 읽지 못한 장소 {}곳: {} — 장소명이 서울시 목록과 같은지 확인하세요", unreadable.size(), unreadable);
        } else if (read == 0 && !unreadable.isEmpty()) {
            log.warn("[도시데이터] 응답을 하나도 읽지 못했습니다 (예: {}) — 인증키 또는 응답 형식을 확인하세요",
                    unreadable.subList(0, Math.min(3, unreadable.size())));
        }

        int closed = incidentMapper.closeMissing(SOURCE, keepRefs, now);
        for (Incident inc : saved) {
            try {
                if (inc.getId() != null) impactService.recomputeOne(inc);
            } catch (Exception e) {
                log.warn("[도시데이터] 영향 노선 계산 실패 '{}': {}", inc.getTitle(), e.toString());
            }
        }
        log.info("[도시데이터] 장소 {}곳 확인 — 지도 반영 {}곳(붐빔 {}, 약간 붐빔 {}, 그중 지연 가능 {}), 해제 {}, 조회 실패 {}, 건너뜀 {} · 오늘 호출 {}회{}",
                read, busy, busy - mild, mild, delay, closed, failed, skipped, callsToday, dailyMax > 0 ? "/" + dailyMax : "");
        if (!busyNames.isEmpty()) log.info("[도시데이터] 붐빔: {}", String.join(", ", busyNames));
        if (consecutiveFails >= MAX_CONSECUTIVE_FAILS) log.warn("[도시데이터] 연속 {}번 조회 실패로 이번 회차를 멈췄습니다 (네트워크·서울시 서버 확인)", MAX_CONSECUTIVE_FAILS);
    }

    private static void pause() {
        try {
            Thread.sleep(GAP_MS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
