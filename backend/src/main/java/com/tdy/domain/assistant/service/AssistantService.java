package com.tdy.domain.assistant.service;

import java.util.List;

import org.springframework.stereotype.Service;

import com.tdy.domain.assistant.dto.AssistantArrival;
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

/**
 * 챗봇 조회 서비스 (API.md §12-1).
 * 도착 조회는 노선 1개만 실시간 활성 등록한다 — /stops/{id}/arrivals 는 정류장의 모든 노선을 등록해 공공데이터 호출이 노선 수만큼 늘어난다.
 */
@Service
public class AssistantService {

    private final BusService busService;
    private final RouteMapper routeMapper;
    private final StopMapper stopMapper;

    public AssistantService(BusService busService, RouteMapper routeMapper, StopMapper stopMapper) {
        this.busService = busService;
        this.routeMapper = routeMapper;
        this.stopMapper = stopMapper;
    }

    /** 노선·정류장 하나의 도착 카드. 접근 중인 차가 없으면 NO_BUS, 이 정류장이 기점(1~2번째)이면 DEPOT */
    public AssistantArrival arrival(String routeId, String stopId) {
        Route route = routeMapper.findById(routeId);
        if (route == null) throw new BusinessException(ErrorCode.ROUTE_NOT_FOUND);
        Stop stop = stopMapper.findById(stopId);
        if (stop == null) throw new BusinessException(ErrorCode.STOP_NOT_FOUND);
        RouteStop here = routeMapper.findStop(routeId, stopId);
        if (here == null) throw new BusinessException(ErrorCode.VALIDATION_ERROR, "이 정류장을 지나지 않는 노선입니다.");

        RouteState state = busService.stateOf(routeId).orElse(null); // 이 노선만 활성 등록 (5분간 30초 폴링)
        List<Arrival> list = busService.arrivalsForRoute(route, state, stopId);
        Arrival first = !list.isEmpty() ? list.get(0)
                : Arrival.noBus(route.getRouteId(), route.getNumber(), route.getType(), route.getTypeGroup(),
                        route.getDestination(), here.getSeq() != null && here.getSeq() <= 2);
        String updatedAt = TimeUtil.iso(state != null ? state.updatedAt() : TimeUtil.now());
        return new AssistantArrival(stopId, stop.getName(), first, updatedAt, state == null || state.stale());
    }
}
