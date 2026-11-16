package com.tdy.infra.external;

import java.util.List;

import com.tdy.domain.search.dto.Place;

/**
 * 장소(POI) 검색 클라이언트 인터페이스 — 카카오 로컬 검색 또는 TMAP POI (tdy.api.search-provider). 키가 없으면 빈 목록.
 */
public interface PoiClient {
    List<Place> search(String keyword, Double lat, Double lng);
}
