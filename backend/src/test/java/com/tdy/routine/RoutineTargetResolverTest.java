package com.tdy.routine;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZonedDateTime;
import java.util.List;

import org.junit.jupiter.api.Test;

import com.tdy.domain.route.dto.Route;
import com.tdy.domain.routine.dto.Routine;
import com.tdy.domain.routine.dto.RoutineItinerary;
import com.tdy.domain.routine.service.RoutineTargetResolver;
import com.tdy.domain.routine.service.RoutineTargetResolver.ItineraryEstimate;
import com.tdy.domain.routine.service.RoutineTargetResolver.RouteEstimate;
import com.tdy.domain.routine.service.RoutineTargetResolver.RoutineTarget;
import com.tdy.global.common.TimeUtil;

/** 알람 규칙 A′ 순수 계산 테스트 (DB·실시간 없음). API.md §9 */
class RoutineTargetResolverTest {

    private static final LocalDate D = LocalDate.of(2026, 11, 3);

    private static ZonedDateTime at(int h, int m) {
        return ZonedDateTime.of(D, LocalTime.of(h, m), TimeUtil.SEOUL);
    }

    private static Route route(String id, String number) {
        Route r = new Route();
        r.setRouteId(id);
        r.setNumber(number);
        return r;
    }

    private static ItineraryEstimate itinerary(long id, RouteEstimate e, int walkMin) {
        RoutineItinerary it = new RoutineItinerary();
        it.setId(id);
        return new ItineraryEstimate(it, List.of(e), e, e.arrival(), e.arrival().minusMinutes(walkMin), "배차 추정");
    }

    @Test
    void 가장_늦게_나가도_되는_경로가_대상이고_알람은_출발시각_마이너스_notify() {
        Routine r = new Routine();
        r.setNotifyMin(10);
        RouteEstimate a = new RouteEstimate(route("A", "1004"), 19, null, null, at(8, 45), false);
        RouteEstimate b = new RouteEstimate(route("B", "G6005"), 9, null, null, at(8, 52), false);
        RoutineTarget t = RoutineTargetResolver.build(r, List.of(itinerary(1, a, 10), itinerary(2, b, 12)), null, false, at(8, 0));
        assertEquals(2L, t.targetItineraryId());   // 08:40 출발 > 08:35 출발
        assertEquals("B", t.targetRouteId());
        assertEquals(at(8, 40), t.departBy());
        assertEquals(at(8, 30), t.alarmAt());
    }

    @Test
    void 사용자가_오늘만_바꾼_경로가_우선() {
        Routine r = new Routine();
        r.setNotifyMin(5);
        RouteEstimate a = new RouteEstimate(route("A", "1004"), 19, null, null, at(8, 45), false);
        RouteEstimate b = new RouteEstimate(route("B", "G6005"), 9, null, null, at(8, 52), false);
        RoutineTarget t = RoutineTargetResolver.build(r, List.of(itinerary(1, a, 10), itinerary(2, b, 12)), 1L, false, at(8, 0));
        assertEquals(1L, t.targetItineraryId());
        assertTrue(t.overridden());
        assertEquals(at(8, 30), t.alarmAt());
    }

    @Test
    void 시간표_추정_희망시각_이전_마지막_버스() {
        Route r = route("A", "1004");
        r.setFirstBus("05:00");
        r.setHeadwayMin(15);
        // 승차 정류장 순번 19 → 기점에서 18×90초 = 27분. 05:27 + 15k ≤ 09:00 → 08:57
        assertEquals(at(8, 57), RoutineTargetResolver.scheduledArrival(r, 19, "09:00", D));
        // 첫차보다 이른 희망 시각이면 첫차
        assertEquals(at(5, 27), RoutineTargetResolver.scheduledArrival(r, 19, "05:00", D));
    }
}
