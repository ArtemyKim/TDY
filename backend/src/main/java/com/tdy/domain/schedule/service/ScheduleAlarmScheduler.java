package com.tdy.domain.schedule.service;

import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZonedDateTime;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.tdy.domain.notification.service.PushService;
import com.tdy.domain.schedule.dto.Schedule;
import com.tdy.domain.schedule.mapper.ScheduleMapper;
import com.tdy.domain.user.dto.User;
import com.tdy.domain.user.mapper.UserMapper;
import com.tdy.global.common.TimeUtil;
import com.tdy.infra.push.PushPayload;

/**
 * 스케줄러 일정 알림 (API.md §9-1·§10). 매 60초, Asia/Seoul 기준. 일정 화면의 "알림 받기"가 켜진 일정만.
 *  - 미리 알림 (SCHEDULE_PRE)   : 출발 시각 pre 분 전 (pre 가 null 이면 없음). 놓쳤으면 10분 안에만 보낸다
 *  - 출발 알림 (SCHEDULE_DEPART): 출발 시각 lead 분 전. 놓쳤어도 출발 시각 5분 뒤까지는 늦게라도 보낸다
 *    (일정을 만든 시점에 알림 시각이 이미 지나 있는 경우 — 출발을 몇 분 뒤로 잡은 시연 — 에도 울리게)
 * 일정당 각각 한 번 (schedules.pre_sent_at / lead_sent_at). 날짜·시각·알림 분을 바꾸면 기록이 비워져 다시 울린다 (ScheduleMapper.update).
 * 계정 설정의 알림(settings.push)이 꺼져 있으면 보내지 않는다. 전달 방식은 루틴 알림과 같다 — 웹 푸시 + 앱이 열려 있으면 화면 알림.
 */
@Component
public class ScheduleAlarmScheduler {

    private static final Logger log = LoggerFactory.getLogger(ScheduleAlarmScheduler.class);
    /** 미리 알림을 놓쳤을 때 이만큼 안이면 보낸다 (서버가 잠깐 멈춘 경우) */
    static final int PRE_LATE_MIN = 10;
    /** 출발 알림은 출발 시각 이만큼 뒤까지 늦게라도 보낸다 */
    static final int DEPART_GRACE_MIN = 5;

    /** 지금 보낼 알림 종류 */
    public enum Due { NONE, PRE, DEPART }

    private final ScheduleMapper mapper;
    private final PushService pushService;
    private final UserMapper userMapper;
    private final ObjectMapper om;

    public ScheduleAlarmScheduler(ScheduleMapper mapper, PushService pushService, UserMapper userMapper, ObjectMapper om) {
        this.mapper = mapper;
        this.pushService = pushService;
        this.userMapper = userMapper;
        this.om = om;
    }

    @Scheduled(cron = "0 * * * * *", zone = "Asia/Seoul")
    public void tick() {
        ZonedDateTime now = TimeUtil.now().withSecond(0).withNano(0);
        LocalDate today = now.toLocalDate();
        // 어제 일정은 출발 유예(자정 직후)까지, 내일 일정은 "1일 전" 미리 알림까지 걸릴 수 있다
        for (Schedule s : mapper.findAlarmCandidates(today.minusDays(1).toString(), today.plusDays(1).toString())) {
            try {
                process(s, now);
            } catch (Exception e) {
                log.warn("일정 알림 처리 실패 id={}: {}", s.getId(), e.toString());
            }
        }
    }

    private void process(Schedule s, ZonedDateTime now) {
        ZonedDateTime departAt = departAt(s);
        if (departAt == null) return;
        Due due = dueOf(now, departAt, s.getPre(), s.getLead(), s.getPreSentAt() != null, s.getLeadSentAt() != null);
        if (due == Due.NONE) return;
        User user = userMapper.findById(s.getUserId());
        if (user == null || !user.pushEnabled()) return;

        // 장소를 하나도 안 고른 일정(이름만 저장)은 "? → ?" 대신 출발·도착 부분을 빼고 보낸다
        String from = name(s.getFromJson()), to = name(s.getToJson());
        String route = "?".equals(from) && "?".equals(to) ? "" : " · " + from + " → " + to;
        String at = departAt.format(TimeUtil.HHMM);
        String url = s.getItineraryJson() != null && !s.getItineraryJson().isBlank() ? "/schedules/" + s.getId() + "/map" : "/schedules";
        long left = Duration.between(now, departAt).toMinutes();
        if (due == Due.DEPART) {
            if (mapper.markLeadSent(s.getId()) == 0) return;
            mapper.markPreSent(s.getId()); // 출발 알림이 나갔으면 미리 알림은 더 보낼 이유가 없다
            String body = (left >= 1 ? left + "분 뒤 나갈 시간이에요" : "지금 나갈 시간이에요") + " — " + at + " 출발" + route;
            pushService.send(s.getUserId(), PushPayload.schedule("SCHEDULE_DEPART", "출발 알림 · " + s.getTitle(), body, url));
            log.info("[일정 DEPART] id={} user={} {}", s.getId(), s.getUserId(), body);
        } else {
            if (mapper.markPreSent(s.getId()) == 0) return;
            String body = leftText(left) + " " + at + " 출발" + route;
            pushService.send(s.getUserId(), PushPayload.schedule("SCHEDULE_PRE", "일정 미리 알림 · " + s.getTitle(), body, url));
            log.info("[일정 PRE] id={} user={} {}", s.getId(), s.getUserId(), body);
        }
    }

    /**
     * 순수 계산: 지금 보낼 알림 종류.
     *  출발 알림 = [출발 − lead, 출발 + DEPART_GRACE_MIN) 이고 아직 안 보냄
     *  미리 알림 = pre 가 있고 [출발 − pre, 출발 − pre + PRE_LATE_MIN) 이고 아직 안 보냄. 단, 출발 알림 시각이 이미 됐으면 출발 알림만 보낸다
     *  (미리 알림과 출발 알림이 같은 분이면 출발 알림 하나)
     */
    public static Due dueOf(ZonedDateTime now, ZonedDateTime departAt, Integer pre, Integer lead, boolean preSent, boolean leadSent) {
        ZonedDateTime leadAt = departAt.minusMinutes(lead == null ? 0 : Math.max(0, lead));
        if (!leadSent && !now.isBefore(leadAt) && now.isBefore(departAt.plusMinutes(DEPART_GRACE_MIN))) return Due.DEPART;
        if (pre != null && !preSent && !leadSent) {
            ZonedDateTime preAt = departAt.minusMinutes(Math.max(0, pre));
            if (!now.isBefore(preAt) && now.isBefore(preAt.plusMinutes(PRE_LATE_MIN)) && now.isBefore(leadAt)) return Due.PRE;
        }
        return Due.NONE;
    }

    /** 일정의 출발 시각 (date + time, 서울). 형식이 틀리면 null */
    static ZonedDateTime departAt(Schedule s) {
        try {
            LocalTime t = TimeUtil.parseHHmm(s.getTime());
            return t == null ? null : ZonedDateTime.of(LocalDate.parse(s.getDate()), t, TimeUtil.SEOUL);
        } catch (Exception e) {
            return null;
        }
    }

    /** "30분 뒤" / "2시간 뒤" / "내일" */
    static String leftText(long minutes) {
        if (minutes >= 1440) return "내일";
        if (minutes >= 120 && minutes % 60 == 0) return (minutes / 60) + "시간 뒤";
        return Math.max(0, minutes) + "분 뒤";
    }

    /** 장소 JSON({name,lat,lng}) 의 이름. 없으면 "?" */
    private String name(String json) {
        if (json == null || json.isBlank()) return "?";
        try {
            String n = om.readTree(json).path("name").asText("");
            return n.isBlank() ? "?" : n;
        } catch (Exception e) {
            return "?";
        }
    }
}
