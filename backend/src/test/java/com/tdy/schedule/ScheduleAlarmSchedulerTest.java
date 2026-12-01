package com.tdy.schedule;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.ZonedDateTime;

import org.junit.jupiter.api.Test;

import com.tdy.domain.schedule.service.ScheduleAlarmScheduler;
import com.tdy.global.common.TimeUtil;

/** 스케줄러 일정의 출발 알림을 언제 보내는지 (ScheduleAlarmScheduler.departDue) — 네트워크·DB 없음 */
class ScheduleAlarmSchedulerTest {

    private static ZonedDateTime at(int h, int m) {
        return ZonedDateTime.of(2026, 11, 16, h, m, 0, 0, TimeUtil.SEOUL);
    }

    // 14:00 출발, 출발 알림 5분 전(13:55)
    private static final ZonedDateTime DEPART = at(14, 0);

    private static boolean due(ZonedDateTime now, Integer lead, boolean leadSent) {
        return ScheduleAlarmScheduler.departDue(now, DEPART, lead, leadSent);
    }

    @Test
    void 출발_알림은_알림_시각에_한_번() {
        assertFalse(due(at(13, 54), 5, false));
        assertTrue(due(at(13, 55), 5, false));
        assertFalse(due(at(13, 56), 5, true)); // 이미 보냈으면 다시 보내지 않는다
    }

    @Test
    void 출발_알림은_놓쳐도_출발_5분_뒤까지_늦게라도_보낸다() {
        // 출발을 3분 뒤로 잡고 일정을 만든 경우: 알림 시각(13:55)은 이미 지났지만 울려야 한다
        assertTrue(due(at(13, 57), 5, false));
        assertTrue(due(at(14, 4), 5, false));
        assertFalse(due(at(14, 5), 5, false));
    }

    @Test
    void 알림_분이_0이거나_없으면_출발_시각에() {
        assertFalse(due(at(13, 59), 0, false));
        assertTrue(due(at(14, 0), 0, false));
        assertTrue(due(at(14, 0), null, false));
    }
}
