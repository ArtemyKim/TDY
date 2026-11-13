package com.tdy.domain.prediction.dto;

import java.util.List;

/** GET /predictions/hourly 응답 (API.md §4). 05~23시. */
public record HourlyResponse(String routeId, String stopId, String modelVersion, List<HourlySeat> hours) {
}
