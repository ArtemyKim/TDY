package com.tdy.domain.subway.dto;

import java.util.List;

/** GET /subway/positions 응답 (NFR-02: updatedAt, stale). */
public record SubwayPositionsResponse(String line, List<TrainPosition> trains, String updatedAt, boolean stale) {
}
