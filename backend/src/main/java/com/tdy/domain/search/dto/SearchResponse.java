package com.tdy.domain.search.dto;

import java.util.List;

import com.tdy.domain.route.dto.Route;
import com.tdy.domain.stop.dto.Station;
import com.tdy.domain.stop.dto.Stop;

/** GET /search 응답 (API.md §2). FR-02 통합 검색. */
public record SearchResponse(List<Route> routes, List<Stop> stops, List<Station> stations, List<Place> places) {
}
