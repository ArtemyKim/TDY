package com.tdy.domain.transit.dto;

import java.util.List;

import com.tdy.domain.incident.model.IncidentImpact;

/** POST /transit/routes 응답 (API.md §7). incidents = 경로의 BUS 구간 노선에 걸린 이례상황. source = "TMAP" | "MOCK". */
public record TransitResponse(List<Itinerary> itineraries, List<IncidentImpact> incidents, String source) {
}
