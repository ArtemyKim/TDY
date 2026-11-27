package com.tdy.domain.search.service;

import java.util.List;
import java.util.Locale;

import org.springframework.stereotype.Service;

import com.tdy.domain.route.dto.Route;
import com.tdy.domain.route.service.RouteDiscoveryService;
import com.tdy.domain.search.dto.Place;
import com.tdy.domain.search.dto.ReverseGeocodeResponse;
import com.tdy.domain.search.dto.SearchResponse;
import com.tdy.domain.stop.dto.Station;
import com.tdy.domain.stop.dto.Stop;
import com.tdy.domain.stop.service.StopService;
import com.tdy.global.common.GeoUtil;
import com.tdy.infra.external.GeocodeClient;
import com.tdy.infra.external.PoiClient;

/**
 * 통합 검색 서비스 (FR-02, API.md §2). 노선번호/정류장명/역명은 DB, 장소는 카카오 또는 TMAP 장소 검색(tdy.api.search-provider, 키 없으면 빈 목록). 각 최대 20건.
 * lat/lng 가 있으면 정류장에 distanceM 을 채워 가까운 순으로 정렬한다. 정류장에는 routeNumbers(≤6) 미리보기가 붙는다.
 * 역지오코딩(/geocode/reverse)은 카카오·TMAP 키가 둘 다 없으면 "위도,경도" 문자열을 주소로 쓴다.
 */
@Service
public class SearchService {

    public static final int LIMIT = 20;

    private final StopService stopService;
    private final PoiClient poiClient;
    private final GeocodeClient geocodeClient;
    private final RouteDiscoveryService discovery;

    public SearchService(StopService stopService, PoiClient poiClient, GeocodeClient geocodeClient, RouteDiscoveryService discovery) {
        this.stopService = stopService;
        this.poiClient = poiClient;
        this.geocodeClient = geocodeClient;
        this.discovery = discovery;
    }

    public SearchResponse search(String q, Double lat, Double lng) {
        String k = q == null ? "" : q.trim();
        if (k.isEmpty()) return new SearchResponse(List.of(), List.of(), List.of(), List.of());
        List<Route> routes = discovery.searchByNumber(k);
        if (routes.size() > LIMIT) routes = routes.subList(0, LIMIT);
        List<Stop> stops = stopService.searchByName(k, LIMIT);
        // 검색 결과의 정류장 아래 줄에 "어디 방면"(다음 정류장 이름)을 보여 주려고 채운다 — LIMIT 개라 IN 쿼리 한 번
        stopService.fillDirections(stops);
        if (lat != null && lng != null) {
            for (Stop s : stops) s.setDistanceM((int) Math.round(GeoUtil.distanceM(lat, lng, s.getLat(), s.getLng())));
            stops = stops.stream().sorted((a, b) -> Integer.compare(a.getDistanceM(), b.getDistanceM())).toList();
        }
        List<Station> stations = stopService.searchStations(k, LIMIT);
        List<Place> places = poiClient.search(k, lat, lng);
        if (places.size() > LIMIT) places = places.subList(0, LIMIT);
        return new SearchResponse(routes, stops, stations, places);
    }

    /** 좌표 → 주소 + 가장 가까운 정류장(500m 안, 없으면 null) */
    public ReverseGeocodeResponse reverse(double lat, double lng) {
        String address = null;
        try {
            address = geocodeClient.reverse(lat, lng);
        } catch (Exception ignore) { /* 아래 좌표 문자열로 대체 */ }
        if (address == null || address.isBlank()) address = String.format(Locale.ROOT, "%.5f,%.5f", lat, lng);
        Stop nearest = null;
        try {
            nearest = stopService.nearest(lat, lng, 500);
        } catch (Exception ignore) { /* 정류장 조회 실패는 주소만 돌려준다 */ }
        return new ReverseGeocodeResponse(address, nearest);
    }
}
