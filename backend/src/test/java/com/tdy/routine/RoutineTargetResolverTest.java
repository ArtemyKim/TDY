package com.tdy.routine;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZonedDateTime;
import java.util.List;

import org.junit.jupiter.api.Test;

import com.tdy.domain.bus.dto.Arrival;
import com.tdy.domain.bus.service.BusService;
import com.tdy.domain.route.dto.Route;
import com.tdy.domain.route.mapper.RouteMapper;
import com.tdy.domain.routine.dto.Routine;
import com.tdy.domain.routine.dto.RoutineItinerary;
import com.tdy.domain.routine.service.RoutineTargetResolver;
import com.tdy.domain.routine.service.SubwayTimetable;
import com.tdy.domain.transit.dto.Itinerary;
import com.tdy.domain.transit.dto.Leg;
import com.tdy.domain.transit.dto.LegRoute;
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
        return new ItineraryEstimate(it, List.of(e), e, e.arrival(), e.arrival().minusMinutes(walkMin), RoutineTargetResolver.BASIS_REALTIME);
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

    // ---------- 도착정보 API 기준 대상 결정 (BusService 는 목) ----------

    private final BusService busService = mock(BusService.class);
    private final RouteMapper routeMapper = mock(RouteMapper.class);
    private final RoutineTargetResolver resolver = new RoutineTargetResolver(routeMapper, busService, mock(SubwayTimetable.class));
    private final Route bus = route("R1", "M4403");

    /** 희망 탑승 시각이 지금부터 afterMin 분 뒤인 루틴 (도보 5분, 알림 10분 전). 자정을 넘기는 시각이면 테스트를 건너뛴다 */
    private Routine routineBoardingIn(int afterMin) {
        ZonedDateTime board = TimeUtil.now().plusMinutes(afterMin);
        assumeTrue(board.toLocalDate().equals(TimeUtil.now().toLocalDate()) && TimeUtil.now().getHour() >= 1);
        when(routeMapper.findById("R1")).thenReturn(bus);
        LegRoute lr = new LegRoute("R1", "M4403", "광역급행", "EXPRESS", null, "S1", "S9", 26, 40, null, null);
        Itinerary itinerary = new Itinerary("i1", 40, 20000, null, 0, 2800, null, "BUS", null,
                List.of(Leg.bus(30, 20000, null, null, 14, List.of(), List.of(lr))));
        RoutineItinerary it = new RoutineItinerary();
        it.setId(1L);
        it.setWalkToFirstMin(5);
        it.setItinerary(itinerary);
        Routine r = new Routine();
        r.setBoardTime(board.toLocalTime().format(TimeUtil.HHMM));
        r.setNotifyMin(10);
        r.setItineraries(List.of(it));
        return r;
    }

    /** 지금부터 afterSec 초 뒤 도착하는 차 */
    private static Arrival arriving(String vehicleId, int afterSec) {
        return new Arrival("R1", "M4403", "광역급행", "EXPRESS", "강남역", vehicleId, 3, "판교역", afterSec,
                TimeUtil.iso(TimeUtil.now().plusSeconds(afterSec)), null, 20, 12, null, false, List.of(), "ARRIVING", null);
    }

    private static ZonedDateTime boardAt(Routine r) {
        return TimeUtil.todayAt(r.getBoardTime());
    }

    @Test
    void 희망_시각_이전에_오는_마지막_버스가_대상() {
        Routine r = routineBoardingIn(20);
        // 5분 뒤 · 14분 뒤 · (희망 시각 넘는) 25분 뒤
        when(busService.arrivalsForRoute(any(), any(), eq("S1"))).thenReturn(List.of(arriving("V1", 300), arriving("V2", 840)));
        when(busService.arrivalsForRouteExtended(any(), eq("S1")))
                .thenReturn(List.of(arriving("V1", 300), arriving("V2", 840), arriving("V3", 1500)));

        RoutineTarget t = resolver.resolve(r, null, null, true);
        assertEquals("REALTIME", t.arrivalInfo());
        assertEquals("V2", t.targetRoute().live().vehicleId());   // V3 는 희망 시각을 넘는다
        assertEquals(t.targetArrival().minusMinutes(5), t.departBy());
        assertEquals(t.targetArrival().minusMinutes(15), t.alarmAt());
        assertTrue(t.targetArrival().isBefore(boardAt(r).plusMinutes(1)));
    }

    @Test
    void 두번째_차가_희망_시각을_넘으면_한번만_조회한다() {
        Routine r = routineBoardingIn(20);
        when(busService.arrivalsForRoute(any(), any(), eq("S1"))).thenReturn(List.of(arriving("V1", 300), arriving("V2", 1500)));

        RoutineTarget t = resolver.resolve(r, null, null, true);
        assertEquals("V1", t.targetRoute().live().vehicleId());
        verify(busService, never()).arrivalsForRouteExtended(any(), any());
    }

    @Test
    void 네_대가_모두_희망_시각_이전이면_정하지_않고_희망_시각_기준() {
        Routine r = routineBoardingIn(25);
        List<Arrival> four = List.of(arriving("V1", 120), arriving("V2", 420), arriving("V3", 720), arriving("V4", 1020));
        when(busService.arrivalsForRoute(any(), any(), eq("S1"))).thenReturn(four.subList(0, 2));
        when(busService.arrivalsForRouteExtended(any(), eq("S1"))).thenReturn(four);

        RoutineTarget t = resolver.resolve(r, null, null, true);
        assertEquals("NO_INFO", t.arrivalInfo());
        assertEquals(boardAt(r), t.targetArrival());              // 버스 도착이 아니라 희망 탑승 시각
        assertEquals(boardAt(r).minusMinutes(15), t.alarmAt());   // 도보 5 + 알림 10
    }

    @Test
    void 호출_실패면_시간표로_추정하지_않고_희망_시각_기준() {
        Routine r = routineBoardingIn(20);
        when(busService.arrivalsForRoute(any(), any(), eq("S1"))).thenReturn(List.of(
                Arrival.noInfo("R1", "M4403", "광역급행", "EXPRESS", "강남역", "CALL_FAILED", "QUOTA_EXCEEDED")));

        RoutineTarget t = resolver.resolve(r, null, null, true);
        assertEquals("CALL_FAILED", t.arrivalInfo());
        assertTrue(t.stale());
        assertEquals(boardAt(r), t.targetArrival());
        assertEquals(boardAt(r).minusMinutes(15), t.alarmAt());
    }

    @Test
    void 실시간_구간_전에는_조회하지_않고_시간표_추정() {
        Routine r = routineBoardingIn(90);

        RoutineTarget t = resolver.resolve(r, null, null, true);
        assertEquals("ESTIMATE", t.arrivalInfo());
        assertEquals(RoutineTargetResolver.scheduledArrival(bus, 26, r.getBoardTime(), TimeUtil.today()), t.targetArrival());
        assertEquals(t.targetArrival().minusMinutes(15), t.alarmAt());   // 도보 5 + 알림 10
        verify(busService, never()).arrivalsForRoute(any(), any(), any());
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
