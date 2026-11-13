package com.tdy.domain.subway.dto;

/**
 * 지하철 열차 위치 한 건 (API.md §5 /subway/positions).
 */
public record TrainPosition(String trainNo, String stationId, String stationName, Double lat, Double lng,
                            String direction) {
}
