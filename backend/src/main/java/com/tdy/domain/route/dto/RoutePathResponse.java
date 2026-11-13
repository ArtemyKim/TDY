package com.tdy.domain.route.dto;

import java.util.List;

/**
 * GET /routes/{routeId}/path 응답 (API.md §4).
 * fromStop/toStop 을 지정해 구간만 잘라 받은 경우 그 정류장 정보가 함께 온다 (지도에 출발·도착 핀 표시용). 아니면 null.
 */
public record RoutePathResponse(String routeId, List<PathPoint> points, RouteStop fromStop, RouteStop toStop) {
    public RoutePathResponse(String routeId, List<PathPoint> points) {
        this(routeId, points, null, null);
    }
}
