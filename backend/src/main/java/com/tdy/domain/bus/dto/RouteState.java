package com.tdy.domain.bus.dto;

import java.time.ZonedDateTime;
import java.util.List;

/**
 * BusStateCache 에 저장되는 노선 하나의 실시간 상태.
 * - buses: 마지막 정상 수집 결과
 * - updatedAt: 마지막 정상 수집 시각
 * - stale: 직전 폴링이 실패해 옛 값을 보여주는 중이면 true (NFR-02)
 */
public record RouteState(String routeId, List<Bus> buses, ZonedDateTime updatedAt, boolean stale) {

    public RouteState withStale(boolean s) {
        return new RouteState(routeId, buses, updatedAt, s);
    }
}
