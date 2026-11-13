package com.tdy.domain.bus.dto;

import java.util.List;

/**
 * GET /routes/{routeId}/buses 및 SSE `buses` 이벤트 본문 (API.md §3). NFR-02: updatedAt, stale 포함.
 */
public record RouteBusesResponse(String routeId, List<Bus> buses, String updatedAt, boolean stale) {
}
