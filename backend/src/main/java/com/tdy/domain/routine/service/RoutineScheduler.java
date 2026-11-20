package com.tdy.domain.routine.service;

import java.time.LocalDate;
import java.time.ZonedDateTime;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import com.tdy.domain.incident.citydata.CitydataParser;
import com.tdy.domain.incident.model.IncidentImpact;
import com.tdy.domain.notification.service.PushService;
import com.tdy.domain.routine.dto.Routine;
import com.tdy.domain.routine.dto.RoutineDaily;
import com.tdy.domain.routine.service.RoutineTargetResolver.RouteEstimate;
import com.tdy.domain.routine.service.RoutineTargetResolver.RoutineTarget;
import com.tdy.domain.user.dto.User;
import com.tdy.domain.user.mapper.UserMapper;
import com.tdy.global.common.TimeUtil;
import com.tdy.infra.push.PushPayload;

/**
 * 루틴 알람 스케줄러 (FR-07, FR-11, API.md §9·§10). 매 60초, Asia/Seoul 기준.
 *  - 오늘 요일에 해당하는 enabled 루틴마다 대상 버스를 결정(RoutineService.resolveToday)
 *  - 탑승 30분 전부터는 대상 결정이 도착정보 API 를 조회한다 (이 스케줄러가 60초마다 돌면서 갱신). 도착 정보가 없으면 희망 탑승 시각 기준으로 알린다.
 *    그 전에는 시간표 추정이라 버스 루틴의 알림을 보내지 않는다 (추정은 화면 표시용)
 *  - DEPART: alarmAt 이 되면 하루 1회 — routine_daily.depart_sent_at. 놓쳤어도 대상 버스가 오기 전이면 늦게라도 보낸다 (departDue).
 *      "10분 내 출발하세요 — 08:55 도착 · 예상 좌석 2석" / 도착 정보가 없으면 "10분 내 출발하세요 — 버스 도착 정보 없음 · 09:00 탑승 기준". 루틴을 고쳐 알림 시각이 바뀌면 그날 기록을 지워 다시 울린다 (RoutineService.update)
 *  - BOARDING_CHECK: 대상 도착 시각에 하루 1회 — routine_daily.boarding_check_sent_at ("08:55 1004번에 탔나요?")
 *  - INCIDENT: 선택 경로의 버스 구간에 새 이례상황이 걸리면 하루 1회 (메모리 기록, 재시작 시 다시 보낼 수 있음)
 * 사용자 설정(settings.push / departAlarm / boardingCheck)이 꺼져 있으면 보내지 않는다. 알람 시각은 이례상황으로 당기지 않는다.
 * payload url 은 /notification/{routineId}.
 */
@Component
public class RoutineScheduler {

    private static final Logger log = LoggerFactory.getLogger(RoutineScheduler.class);
    /** 알람 분을 놓쳤을 때 이만큼 안이면 보낸다 (서버가 잠깐 멈춘 경우) */
    private static final int LATE_TOLERANCE_MIN = 3;

    private final RoutineService routineService;
    private final PushService pushService;
    private final UserMapper userMapper;
    /** "routineId:date:incidentId" — 오늘 이미 보낸 이례상황 알림 */
    private final Set<String> incidentNotified = ConcurrentHashMap.newKeySet();
    private LocalDate notifiedDate = null;

    public RoutineScheduler(RoutineService routineService, PushService pushService, UserMapper userMapper) {
        this.routineService = routineService;
        this.pushService = pushService;
        this.userMapper = userMapper;
    }

    @Scheduled(cron = "0 * * * * *", zone = "Asia/Seoul")
    public void tick() {
        ZonedDateTime now = TimeUtil.now().withSecond(0).withNano(0);
        resetDailyIfNeeded(now.toLocalDate());
        String today = TimeUtil.dayCode(now.getDayOfWeek());
        for (Routine r : routineService.allEnabled()) {
            try {
                if (!r.runsOn(today) || r.getItineraries().isEmpty()) continue;
                process(r, now);
            } catch (Exception e) {
                log.warn("루틴 처리 실패 id={}: {}", r.getId(), e.toString());
            }
        }
    }

    /**
     * 출발 알림 본문: "10분 내 출발하세요 — 08:40 1004번 도착 · 예상 좌석 2석".
     * minutesLeft = 집에서 나가야 하는 시각까지 남은 분. 알림이 늦게 나가 1분도 안 남았으면 "지금 출발하세요".
     */
    static String departBody(Routine r, RoutineTarget t, long minutesLeft) {
        RouteEstimate e = t.targetRoute();
        String info = t.arrivalInfo();
        if (e != null && ("NO_INFO".equals(info) || "CALL_FAILED".equals(info))) {
            // 탈 버스의 도착 정보가 없다 — 시간표로 추정하지 않고 희망 탑승 시각 기준으로 알린다
            return (minutesLeft >= 1 ? minutesLeft + "분 내 출발하세요 — " : "지금 출발하세요 — ")
                    + ("CALL_FAILED".equals(info) ? "버스 도착 정보 호출 실패" : "버스 도착 정보 없음")
                    + " · " + t.targetArrival().format(TimeUtil.HHMM) + " 탑승 기준";
        }
        String what = e != null ? e.route().getNumber() + "번 도착" : "열차 (" + (t.target() != null ? t.target().itinerary().getSummary() : "") + ")";
        StringBuilder body = new StringBuilder()
                .append(minutesLeft >= 1 ? minutesLeft + "분 내 출발하세요 — " : "지금 출발하세요 — ")
                .append(t.targetArrival().format(TimeUtil.HHMM)).append(" ").append(what);
        if (e != null && e.live() != null && e.live().predictedSeat() != null) {
            body.append(" · 예상 좌석 ").append(e.live().predictedSeat()).append("석");
        } else if (e != null && e.live() != null && e.live().remainSeat() != null) {
            body.append(" · 현재 좌석 ").append(e.live().remainSeat()).append("석");
        }
        return body.toString();
    }

    /**
     * 비상 알림 — 사용자가 버튼으로 직접 울린다. 예약 시각·"오늘 이미 보냄"·알림 설정과 무관하게 지금 바로 보낸다.
     * 오늘 대상 경로를 계산할 수 있으면 평소 출발 알림과 같은 문구로, 없으면(요일 아님·실시간 없음) 간단한 문구로.
     * 푸시가 안 가더라도 화면에서 같은 내용을 바로 띄울 수 있게 보낸 내용을 돌려준다.
     */
    public PushPayload fireDepartNow(long userId, long routineId) {
        Routine r = routineService.get(userId, routineId);
        ZonedDateTime now = TimeUtil.now().withSecond(0).withNano(0);
        String body;
        try {
            RoutineDaily d = routineService.daily(r.getId(), now.toLocalDate());
            RoutineTarget t = r.getItineraries().isEmpty() ? null : routineService.resolveToday(r, d);
            body = t != null ? departBody(r, t, r.getNotifyMin() == null ? 0 : r.getNotifyMin())
                    : "지금 출발하세요 — " + r.getFromName() + " → " + r.getToName();
        } catch (Exception e) {
            log.debug("비상 알림 대상 계산 실패 id={}: {}", routineId, e.toString());
            body = "지금 출발하세요 — " + r.getFromName() + " → " + r.getToName();
        }
        PushPayload payload = PushPayload.depart(r.getId(), "출발 알림 · " + r.getName(), body);
        pushService.send(userId, payload);
        log.info("[루틴 수동 DEPART] id={} user={} {}", r.getId(), userId, body);
        return payload;
    }

    private synchronized void resetDailyIfNeeded(LocalDate today) {
        if (!today.equals(notifiedDate)) {
            incidentNotified.clear();
            notifiedDate = today;
        }
    }

    private void process(Routine r, ZonedDateTime now) {
        RoutineDaily d = routineService.daily(r.getId(), now.toLocalDate());
        RoutineTarget t = routineService.resolveToday(r, d);
        if (t == null) return;
        User user = userMapper.findById(r.getUserId());
        if (user == null) return;

        if (!user.pushEnabled()) return;
        // 버스 루틴의 알림은 도착정보 API 로 정한 시각에만 보낸다. 실시간 구간 전(시간표 추정)에는 보내지 않는다 — 추정은 화면 표시용
        boolean estimateOnly = "ESTIMATE".equals(t.arrivalInfo());

        // 1) 출발 알림 — 알림 시각부터 대상 버스가 정류장에 올 때까지, 하루 1회 (departDue 참고)
        if (!estimateOnly && Boolean.TRUE.equals(r.getDepartAlarm()) && user.departAlarmEnabled()
                && departDue(now, t.alarmAt(), t.targetArrival()) && d.getDepartSentAt() == null) {
            if (routineService.markDepartSent(r.getId(), t)) {
                String body = departBody(r, t, java.time.Duration.between(now, t.departBy()).toMinutes());
                pushService.send(r.getUserId(), PushPayload.depart(r.getId(), "출발 알림 · " + r.getName(), body));
                log.info("[루틴 DEPART] id={} user={} {}", r.getId(), r.getUserId(), body);
            }
        }

        // 2) 탑승 확인
        if (!estimateOnly && Boolean.TRUE.equals(r.getBoardingCheck()) && user.boardingCheckEnabled()
                && due(now, t.targetArrival()) && d.getBoardingCheckSentAt() == null) {
            if (routineService.markBoardingCheckSent(r.getId(), t)) {
                RouteEstimate e = t.targetRoute();
                String body = t.targetArrival().format(TimeUtil.HHMM) + " " + (e != null ? e.route().getNumber() + "번에" : "열차에") + " 탔나요?";
                pushService.send(r.getUserId(), PushPayload.boardingCheck(r.getId(), "탑승 확인 · " + r.getName(), body));
                log.info("[루틴 BOARDING_CHECK] id={} user={} {}", r.getId(), r.getUserId(), body);
            }
        }

        // 3) 이례상황 — 등록 노선 구간에 새로 걸린 것, 하루 1회
        for (IncidentImpact i : routineService.incidentsOf(r)) {
            // "약간 붐빔" 인파는 지도·칩에만 보여 주고 푸시는 보내지 않는다 (번화가는 낮 동안 거의 늘 약간 붐빔이라 알림이 매일 온다)
            if ("CROWD".equals(i.getKind()) && i.getTitle() != null && i.getTitle().contains(CitydataParser.MILD_LABEL)) continue;
            String key = r.getId() + ":" + now.toLocalDate() + ":" + i.getIncidentId();
            if (!incidentNotified.add(key)) continue;
            String body = i.getKindLabel() + " · " + i.getTitle() + " — " + i.getNumber() + "번 "
                    + (i.getFromStop() != null ? i.getFromStop().getName() : "") + "~" + (i.getToStop() != null ? i.getToStop().getName() : "")
                    + ("CROWD".equals(i.getKind()) ? " 구간 주변" : " 구간 지연/우회 가능")
                    + (i.getDetourText() != null ? " · " + i.getDetourText() : "");
            String title = "CROWD".equals(i.getKind()) ? "내 루틴 노선 주변 인파" : "내 루틴 노선에 이례상황";
            pushService.send(r.getUserId(), PushPayload.incident(r.getId(), title, body));
            log.info("[루틴 INCIDENT] id={} user={} {}", r.getId(), r.getUserId(), body);
        }
    }

    /**
     * 출발 알림을 지금 보내야 하는가: 알림 시각이 됐고, 대상 버스(열차)가 아직 정류장에 오지 않았을 때.
     * 예전에는 "알림 시각 + 3분" 안에서만 보냈는데, 그러면 이런 경우에 그날 알림이 아예 안 갔다:
     *  - 루틴을 만들거나 고친 시점에 알림 시각이 이미 지나 있을 때 (시연에서 탑승 시각을 몇 분 뒤로 잡는 경우)
     *  - 실시간 보정으로 버스 도착이 당겨져 알림 시각이 한 번에 3분 넘게 앞으로 옮겨갔을 때
     *  - 그 3분 동안 서버가 꺼져 있었을 때
     * 버스가 오기 전이면 늦게라도 한 번 보내는 편이 낫다 (문구는 남은 시간에 맞춘다). 버스가 지나간 뒤에는 보내지 않는다.
     */
    public static boolean departDue(ZonedDateTime now, ZonedDateTime alarmAt, ZonedDateTime targetArrival) {
        return !now.isBefore(alarmAt.withSecond(0).withNano(0)) && now.isBefore(targetArrival);
    }

    /** now 가 at 의 분과 같거나, at 을 LATE_TOLERANCE_MIN 안으로 지났을 때 */
    private static boolean due(ZonedDateTime now, ZonedDateTime at) {
        ZonedDateTime a = at.withSecond(0).withNano(0);
        return !now.isBefore(a) && now.isBefore(a.plusMinutes(LATE_TOLERANCE_MIN + 1));
    }
}
