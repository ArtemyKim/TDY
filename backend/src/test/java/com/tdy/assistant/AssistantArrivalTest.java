package com.tdy.assistant;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.tdy.domain.assistant.dto.AssistantArrival;
import com.tdy.domain.assistant.service.AssistantService;
import com.tdy.domain.bus.dto.Arrival;
import com.tdy.domain.bus.dto.RouteState;
import com.tdy.domain.bus.service.BusService;
import com.tdy.domain.route.dto.Route;
import com.tdy.domain.route.dto.RouteStop;
import com.tdy.domain.route.mapper.RouteMapper;
import com.tdy.domain.stop.dto.Stop;
import com.tdy.domain.stop.mapper.StopMapper;
import com.tdy.global.common.TimeUtil;
import com.tdy.global.exception.BusinessException;
import com.tdy.global.exception.ErrorCode;

/** 챗봇 도착 카드 (API.md §12-1) — 노선 1개만 조회하고, 차가 없을 때 NO_BUS/DEPOT 을 구분한다 (DB·외부 API 없이 목으로) */
class AssistantArrivalTest {

    private BusService busService;
    private RouteMapper routeMapper;
    private AssistantService service;

    @BeforeEach
    void setUp() {
        busService = mock(BusService.class);
        routeMapper = mock(RouteMapper.class);
        StopMapper stopMapper = mock(StopMapper.class);
        service = new AssistantService(busService, routeMapper, stopMapper);

        Route route = new Route();
        route.setRouteId("R1");
        route.setNumber("1004");
        route.setType("광역직행");
        route.setDestination("서울역");
        when(routeMapper.findById("R1")).thenReturn(route);
        Stop stop = new Stop();
        stop.setStopId("S1");
        stop.setName("고촌역");
        when(stopMapper.findById("S1")).thenReturn(stop);
        when(busService.stateOf("R1")).thenReturn(Optional.of(new RouteState("R1", List.of(), TimeUtil.now(), false)));
    }

    private void stopAtSeq(int seq) {
        RouteStop rs = new RouteStop();
        rs.setStopId("S1");
        rs.setSeq(seq);
        when(routeMapper.findStop("R1", "S1")).thenReturn(rs);
    }

    @Test
    void 오는_차가_있으면_가장_빠른_차_한_대() {
        stopAtSeq(10);
        Arrival a = new Arrival("R1", "1004", "광역직행", "EXPRESS", "서울역", "V1", 2, "장릉입구", 180, null,
                840, 9, 2, null, true, List.of(), "ARRIVING", null);
        when(busService.arrivalsForRoute(any(), any(), eq("S1"))).thenReturn(List.of(a));

        AssistantArrival res = service.arrival("R1", "S1");
        assertEquals("ARRIVING", res.arrival().status());
        assertEquals(180, res.arrival().arrivalSec());
        assertEquals(840, res.arrival().nextArrivalSec());
        assertEquals("고촌역", res.stopName());
        verify(busService).stateOf("R1"); // 정류장 전체가 아니라 이 노선만 조회
    }

    @Test
    void 오는_차가_없으면_NO_BUS_기점이면_DEPOT() {
        when(busService.arrivalsForRoute(any(), any(), eq("S1"))).thenReturn(List.of());
        stopAtSeq(10);
        assertEquals("NO_BUS", service.arrival("R1", "S1").arrival().status());
        stopAtSeq(2);
        assertEquals("DEPOT", service.arrival("R1", "S1").arrival().status());
    }

    @Test
    void 정류장을_지나지_않는_노선이면_VALIDATION_ERROR() {
        when(routeMapper.findStop("R1", "S1")).thenReturn(null);
        BusinessException e = assertThrows(BusinessException.class, () -> service.arrival("R1", "S1"));
        assertEquals(ErrorCode.VALIDATION_ERROR, e.getErrorCode());
    }
}
