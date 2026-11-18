package com.tdy.routine;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.ZonedDateTime;

import org.junit.jupiter.api.Test;

import com.tdy.domain.routine.service.RoutineScheduler;
import com.tdy.global.common.TimeUtil;

/** 출발 알림을 언제 보내는지 (RoutineScheduler.departDue) — 네트워크·DB 없음 */
class RoutineSchedulerTest {

    private static ZonedDateTime at(int h, int m) {
        return ZonedDateTime.of(2026, 11, 16, h, m, 0, 0, TimeUtil.SEOUL);
    }

    // 알림 08:40, 집에서 나갈 시각 08:50, 버스 도착 08:55
    private static final ZonedDateTime ALARM = at(8, 40), ARRIVAL = at(8, 55);

    @Test
    void 알림_시각_전에는_보내지_않는다() {
        assertFalse(RoutineScheduler.departDue(at(8, 39), ALARM, ARRIVAL));
    }

    @Test
    void 알림_시각이_되면_보낸다() {
        assertTrue(RoutineScheduler.departDue(at(8, 40), ALARM, ARRIVAL));
        assertTrue(RoutineScheduler.departDue(at(8, 40), ALARM.plusSeconds(30), ARRIVAL)); // 알림 시각의 초는 버린다 (스케줄러는 매분 0초에 돈다)
    }

    @Test
    void 알림_시각을_놓쳐도_버스가_오기_전이면_늦게라도_보낸다() {
        // 예전 기준(알림 시각 + 3분)으로는 08:44 부터 그날 알림이 아예 안 갔다 — 루틴을 늦게 만들었거나 서버가 잠깐 꺼져 있던 경우
        assertTrue(RoutineScheduler.departDue(at(8, 47), ALARM, ARRIVAL));
        assertTrue(RoutineScheduler.departDue(at(8, 54), ALARM, ARRIVAL));
    }

    @Test
    void 버스가_지나간_뒤에는_보내지_않는다() {
        assertFalse(RoutineScheduler.departDue(at(8, 55), ALARM, ARRIVAL));
        assertFalse(RoutineScheduler.departDue(at(14, 0), ALARM, ARRIVAL)); // 오후에 서버를 켰을 때 아침 알림이 뒤늦게 울리지 않는다
    }
}
