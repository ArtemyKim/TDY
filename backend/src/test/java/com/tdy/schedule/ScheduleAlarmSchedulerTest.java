package com.tdy.schedule;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.time.ZonedDateTime;

import org.junit.jupiter.api.Test;

import com.tdy.domain.schedule.service.ScheduleAlarmScheduler;
import com.tdy.domain.schedule.service.ScheduleAlarmScheduler.Due;
import com.tdy.global.common.TimeUtil;

/** 스케줄러 일정 알림을 언제 보내는지 (ScheduleAlarmScheduler.dueOf) — 네트워크·DB 없음 */
class ScheduleAlarmSchedulerTest {

    private static ZonedDateTime at(int h, int m) {
        return ZonedDateTime.of(2026, 11, 16, h, m, 0, 0, TimeUtil.SEOUL);
    }

    // 14:00 출발, 미리 알림 30분 전(13:30), 출발 알림 5분 전(13:55)
    private static final ZonedDateTime DEPART = at(14, 0);

    private static Due due(ZonedDateTime now, Integer pre, Integer lead, boolean preSent, boolean leadSent) {
        return ScheduleAlarmScheduler.dueOf(now, DEPART, pre, lead, preSent, leadSent);
    }

    @Test
    void 미리_알림과_출발_알림은_각자_시각에() {
        assertEquals(Due.NONE, due(at(13, 29), 30, 5, false, false));
        assertEquals(Due.PRE, due(at(13, 30), 30, 5, false, false));
        assertEquals(Due.NONE, due(at(13, 31), 30, 5, true, false));   // 미리 알림은 한 번
        assertEquals(Due.DEPART, due(at(13, 55), 30, 5, true, false));
        assertEquals(Due.NONE, due(at(13, 56), 30, 5, true, true));    // 출발 알림도 한 번
    }

    @Test
    void 미리_알림이_없으면_출발_알림만() {
        assertEquals(Due.NONE, due(at(13, 30), null, 5, false, false));
        assertEquals(Due.DEPART, due(at(13, 55), null, 5, false, false));
    }

    @Test
    void 출발_알림은_놓쳐도_출발_5분_뒤까지_늦게라도_보낸다() {
        // 출발을 3분 뒤로 잡고 일정을 만든 경우: 알림 시각(13:55)은 이미 지났지만 울려야 한다
        assertEquals(Due.DEPART, due(at(13, 57), null, 5, false, false));
        assertEquals(Due.DEPART, due(at(14, 4), null, 5, false, false));
        assertEquals(Due.NONE, due(at(14, 5), null, 5, false, false));
    }

    @Test
    void 미리_알림은_10분_넘게_놓치면_보내지_않는다() {
        assertEquals(Due.PRE, due(at(13, 39), 30, 5, false, false));
        assertEquals(Due.NONE, due(at(13, 40), 30, 5, false, false)); // 출발 직전에 만든 일정에 "30분 전" 알림이 뒤늦게 오지 않게
    }

    @Test
    void 같은_시각이면_출발_알림_하나만() {
        assertEquals(Due.DEPART, due(at(13, 55), 5, 5, false, false));  // 미리 알림 5분 전 = 출발 알림 5분 전
        assertEquals(Due.DEPART, due(at(14, 0), 0, 0, false, false));   // 둘 다 "출발 시각에"
    }
}
