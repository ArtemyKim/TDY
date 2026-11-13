package com.tdy.domain.bus.service;

import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

import org.springframework.stereotype.Component;

import com.tdy.domain.bus.dto.RouteState;

/**
 * 노선별 실시간 버스 상태를 메모리에 두는 캐시.
 * - 조회 API(/routes/{id}/buses, /stops/{id}/arrivals, 루틴 상태, 예측)는 모두 여기서 읽는다.
 * - 폴링 실패 시 마지막 정상값을 stale=true 로 유지한다 (NFR-02).
 * - 실시간 위치는 단기 캐시만 둔다 (NFR-07).
 */
@Component
public class BusStateCache {

    private final Map<String, RouteState> states = new ConcurrentHashMap<>();

    public Optional<RouteState> get(String routeId) {
        return Optional.ofNullable(states.get(routeId));
    }

    public void put(RouteState state) {
        states.put(state.routeId(), state);
    }

    /** 폴링 실패: 기존 값이 있으면 stale 로 표시만 한다 */
    public void markStale(String routeId) {
        RouteState s = states.get(routeId);
        if (s != null && !s.stale()) states.put(routeId, s.withStale(true));
    }

    public boolean contains(String routeId) {
        return states.containsKey(routeId);
    }
}
