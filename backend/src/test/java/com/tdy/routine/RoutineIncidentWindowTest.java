package com.tdy.routine;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.LocalDate;
import java.time.ZonedDateTime;

import org.junit.jupiter.api.Test;

import com.tdy.domain.incident.model.IncidentImpact;
import com.tdy.domain.routine.service.RoutineService;
import com.tdy.global.common.TimeUtil;

/** 루틴 이례상황 경고의 시간대 판정 (RoutineService.tripWindow + IncidentImpact.overlapsTime) — 네트워크·DB 없음 */
class RoutineIncidentWindowTest {

    private static final LocalDate DAY = LocalDate.of(2026, 12, 1);

    private static ZonedDateTime at(int h, int m) {
        return ZonedDateTime.of(DAY, java.time.LocalTime.of(h, m), TimeUtil.SEOUL);
    }

    private static IncidentImpact incident(ZonedDateTime from, ZonedDateTime to) {
        IncidentImpact i = new IncidentImpact();
        i.setStartsAt(from == null ? null : from.toOffsetDateTime());
        i.setEndsAt(to == null ? null : to.toOffsetDateTime());
        return i;
    }

    // 09:00 탑승 · 첫 도보 10분 · 총 90분 → 이동 08:50~10:20 → 여유 10분씩 08:40~10:30
    private static final ZonedDateTime[] W = RoutineService.tripWindow("09:00", 10, 90, DAY);

    @Test
    void 이동_시간대는_도보를_뺀_출발부터_도착까지에_여유_10분() {
        assertEquals(at(8, 40), W[0]);
        assertEquals(at(10, 30), W[1]);
    }

    @Test
    void 오후_이례상황은_아침_루틴과_겹치지_않는다() {
        assertFalse(incident(at(15, 0), at(18, 0)).overlapsTime(W[0], W[1]));
    }

    @Test
    void 이동_중에_걸치면_겹친다() {
        assertTrue(incident(at(7, 0), at(9, 30)).overlapsTime(W[0], W[1]));
        assertTrue(incident(at(10, 25), at(11, 0)).overlapsTime(W[0], W[1]));
    }

    @Test
    void 여유_경계_바로_밖은_겹치지_않는다() {
        assertTrue(incident(at(10, 30), at(11, 0)).overlapsTime(W[0], W[1]));
        assertFalse(incident(at(10, 31), at(11, 0)).overlapsTime(W[0], W[1]));
        assertTrue(incident(at(7, 0), at(8, 40)).overlapsTime(W[0], W[1]));
        assertFalse(incident(at(7, 0), at(8, 39)).overlapsTime(W[0], W[1]));
    }

    @Test
    void 시각을_모르면_거르지_않는다() {
        assertTrue(incident(null, null).overlapsTime(W[0], W[1]));
        assertNull(RoutineService.tripWindow(null, 10, 90, DAY));
        assertNull(RoutineService.tripWindow("09:00", 10, null, DAY));
    }
}
