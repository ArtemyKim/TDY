package com.tdy.domain.subway.dto;

import java.util.List;

/** GET /stations/{stationId}/arrivals 응답 (NFR-02: updatedAt, stale). */
public record StationArrivalsResponse(String stationId, List<SubwayArrival> arrivals, String updatedAt, boolean stale) {
}
