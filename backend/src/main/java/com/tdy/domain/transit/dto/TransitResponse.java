package com.tdy.domain.transit.dto;

import java.util.List;
import java.util.Map;

import com.tdy.domain.incident.model.IncidentImpact;

/**
 * POST /transit/routes 응답 (API.md §7). incidents = 경로의 BUS 구간 노선에 걸린 이례상황. source = "TMAP" | "MOCK".
 * delays = 이례상황 때문에 더 걸리는 시간(분): 경로 id → 분. 0분인 경로는 넣지 않는다 (DelayCalculator)
 */
public record TransitResponse(List<Itinerary> itineraries, List<IncidentImpact> incidents, String source, Map<String, Integer> delays) {
}
