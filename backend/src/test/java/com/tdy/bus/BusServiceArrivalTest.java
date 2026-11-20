package com.tdy.bus;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.tdy.batch.RouteSyncJob;
import com.tdy.domain.bus.dto.Arrival;
import com.tdy.domain.bus.dto.Bus;
import com.tdy.domain.bus.dto.RouteState;
import com.tdy.domain.bus.dto.StopArrival;
import com.tdy.domain.bus.dto.StopArrivalsResponse;
import com.tdy.domain.bus.service.ActiveRouteRegistry;
import com.tdy.domain.bus.service.BusService;
import com.tdy.domain.bus.service.BusStateCache;
import com.tdy.domain.bus.service.RealtimePollingJob;
import com.tdy.domain.bus.service.StopArrivalFetcher;
import com.tdy.domain.holiday.service.HolidayService;
import com.tdy.domain.prediction.SeatPredictor;
import com.tdy.domain.prediction.dto.PredictionResult;
import com.tdy.domain.route.dto.Route;
import com.tdy.domain.route.dto.RouteStop;
import com.tdy.domain.route.mapper.RouteMapper;
import com.tdy.domain.stop.dto.Stop;
import com.tdy.domain.stop.mapper.StopMapper;
import com.tdy.global.common.TimeUtil;
import com.tdy.infra.external.ArrivalApiException.Reason;

/** 도착 시간은 도착정보 API 값만 쓰고, 얻지 못하면 계산으로 대신하지 않는다 (DB·외부 API 없이 목으로) */
class BusServiceArrivalTest {

    private BusStateCache cache;
    private ActiveRouteRegistry registry;
    private RealtimePollingJob pollingJob;
    private StopArrivalFetcher fetcher;
    private RouteMapper routeMapper;
    private StopMapper stopMapper;
    private SeatPredictor predictor;
    private BusService service;
    private Route express;
    private Stop stop;

    @BeforeEach
    void setUp() {
        cache = new BusStateCache();
        registry = mock(ActiveRouteRegistry.class);
        pollingJob = mock(RealtimePollingJob.class);
        fetcher = mock(StopArrivalFetcher.class);
        routeMapper = mock(RouteMapper.class);
        stopMapper = mock(StopMapper.class);
        predictor = mock(SeatPredictor.class);
        when(predictor.predict(any())).thenReturn(new PredictionResult(7, 0.8, "test"));
        service = new BusService(cache, registry, pollingJob, fetcher, routeMapper, stopMapper, predictor,
                mock(HolidayService.class), mock(RouteSyncJob.class));

        express = new Route();
        express.setRouteId("R1");
        express.setNumber("M4403");
        express.setType("광역급행");
        express.setIsExpress(true);
        when(routeMapper.findById("R1")).thenReturn(express);
        when(routeMapper.findByStopId("S1")).thenReturn(List.of(express));
        stop = new Stop();
        stop.setStopId("S1");
        stop.setName("판교역");
        when(stopMapper.findById("S1")).thenReturn(stop);
        stopAtSeq(26);
    }

    private void stopAtSeq(int seq) {
        RouteStop rs = new RouteStop();
        rs.setStopId("S1");
        rs.setSeq(seq);
        when(routeMapper.findStop("R1", "S1")).thenReturn(rs);
    }

    private void fetched(List<StopArrival> rows, Reason failure) {
        when(fetcher.get(stop)).thenReturn(new StopArrivalFetcher.Result(rows, TimeUtil.now(), failure));
    }

    private static StopArrival.Vehicle vehicle(String id, int sec, int stopsBefore, Integer seat) {
        return new StopArrival.Vehicle(id, null, sec, stopsBefore, "옛골", seat, null, false, false);
    }

    @Test
    void 도착_시간은_API_값이고_정류장_수로_계산하지_않는다() {
        // 2정거장 전인데 526초 (고속도로 구간) — 정류장당 90초였다면 180초
        fetched(List.of(new StopArrival("S1", "R1", 26, List.of(vehicle("V1", 526, 2, 30), vehicle("V2", 1400, 9, 41)))), null);

        List<Arrival> list = service.arrivalsFor("R1", "S1");
        assertEquals(2, list.size());
        Arrival first = list.get(0);
        assertEquals("ARRIVING", first.status());
        assertTrue(first.arrivalSec() >= 524 && first.arrivalSec() <= 526);
        assertEquals(2, first.stopsBefore());
        assertEquals("V1", first.vehicleId());
        assertEquals(30, first.remainSeat());
        assertEquals(7, first.predictedSeat());
        assertTrue(first.nextArrivalSec() >= 1398);       // 다음 차 = API 의 2번째 차
        assertNull(list.get(1).nextArrivalSec());          // 그 뒤는 모른다 (배차 간격으로 추정하지 않는다)
        verify(pollingJob, never()).pollOne(any());        // 좌석이 도착정보에 있으면 위치를 따로 조회하지 않는다
    }

    @Test
    void 호출_실패면_계산하지_않고_CALL_FAILED_와_사유() {
        fetched(List.of(), Reason.QUOTA_EXCEEDED);

        StopArrivalsResponse res = service.getStopArrivals("S1", "ALL");
        assertTrue(res.stale());
        Arrival a = res.arrivals().get(0);
        assertEquals("CALL_FAILED", a.status());
        assertEquals("QUOTA_EXCEEDED", a.failReason());
        assertNull(a.arrivalSec());
    }

    @Test
    void 응답에_노선이_없으면_NO_INFO_기점이면_DEPOT_차가_없으면_NO_BUS() {
        fetched(List.of(), null);
        assertEquals("NO_INFO", service.getStopArrivals("S1", "ALL").arrivals().get(0).status());

        stopAtSeq(1);
        assertEquals("DEPOT", service.getStopArrivals("S1", "ALL").arrivals().get(0).status());

        stopAtSeq(26);
        fetched(List.of(new StopArrival("S1", "R1", 26, List.of())), null);
        assertEquals("NO_BUS", service.getStopArrivals("S1", "ALL").arrivals().get(0).status());
    }

    @Test
    void 도착정보에_좌석이_없는_광역버스는_실시간_위치의_좌석을_쓴다() {
        fetched(List.of(new StopArrival("S1", "R1", 26, List.of(vehicle("V1", 300, 3, null)))), null);
        cache.put(new RouteState("R1", List.of(new Bus("V1", "경기77바2046", null, null, 23, null, 12, null, false, false)),
                TimeUtil.now(), false));

        Arrival a = service.arrivalsFor("R1", "S1").get(0);
        assertEquals(12, a.remainSeat());
        assertEquals(7, a.predictedSeat());
        verify(registry).touch("R1");                      // 좌석이 없을 때만 이 노선의 위치를 활성 등록한다
    }

    @Test
    void 위치_캐시는_60초가_지난_값을_버리고_즉시_폴링은_30초에_한번만() {
        cache.put(new RouteState("R1", List.of(new Bus("V1", "경기77바2046", null, null, 23, null, 12, null, false, false)),
                TimeUtil.now().minusSeconds(50), true));
        assertTrue(cache.get("R1").isPresent());           // 60초 안: 실패한 값이라도 stale 로 보여 준다
        cache.put(new RouteState("R1", List.of(), TimeUtil.now().minusSeconds(61), false));
        assertTrue(cache.get("R1").isEmpty());             // 60초 넘음: 없는 것으로

        when(pollingJob.pollOne("R1")).thenReturn(null);   // 호출 실패
        assertTrue(service.getRouteBuses("R1").stale());
        assertTrue(service.getRouteBuses("R1").buses().isEmpty());
        verify(pollingJob).pollOne("R1");                  // 두 번 물어도 외부 호출은 한 번
    }

    @Test
    void 세번째_네번째_차는_두번째_차가_있는_정류장의_도착정보로_잇는다() {
        // 이 정류장(26번째): 1번째 차 300초, 2번째 차 1750초 (12정거장 전 = 14번째 정류장에 있음)
        fetched(List.of(new StopArrival("S1", "R1", 26, List.of(vehicle("V1", 300, 3, 30), vehicle("V2", 1750, 12, 40)))), null);
        // 14번째 정류장: 그 뒤 두 대가 663초, 842초 뒤 도착
        RouteStop upRs = new RouteStop();
        upRs.setStopId("S0");
        upRs.setSeq(14);
        when(routeMapper.findStops("R1")).thenReturn(List.of(upRs));
        Stop up = new Stop();
        up.setStopId("S0");
        when(stopMapper.findById("S0")).thenReturn(up);
        when(fetcher.get(up)).thenReturn(new StopArrivalFetcher.Result(
                List.of(new StopArrival("S0", "R1", 14, List.of(vehicle("V3", 663, 6, 68), vehicle("V4", 842, 8, 41)))), TimeUtil.now(), null));

        List<Arrival> list = service.arrivalsForRouteExtended(express, "S1");
        assertEquals(4, list.size());
        Arrival third = list.get(2);
        assertEquals("V3", third.vehicleId());
        assertTrue(Math.abs(third.arrivalSec() - (663 + 1750)) <= 2);   // 그 정류장까지 + 그 정류장에서 여기까지
        assertEquals(18, third.stopsBefore());                          // 6 + 12
        assertTrue(Math.abs(list.get(3).arrivalSec() - (842 + 1750)) <= 2);
        // 2대만 묻는 기본 조회는 그대로 2대
        assertEquals(2, service.arrivalsFor("R1", "S1").size());
    }

    @Test
    void 실시간_위치가_없어도_도착_시간은_나온다() {
        fetched(List.of(new StopArrival("S1", "R1", 26, List.of(vehicle("V1", 300, 3, null)))), null);
        when(pollingJob.pollOne("R1")).thenReturn(null);

        Arrival a = service.arrivalsForRoute(express, null, "S1").get(0);
        assertTrue(a.arrivalSec() >= 298);
        assertNull(a.remainSeat());
        assertNull(a.predictedSeat());
        assertEquals(Optional.empty(), cache.get("R1"));
    }
}
