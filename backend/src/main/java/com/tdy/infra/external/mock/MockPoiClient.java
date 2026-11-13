package com.tdy.infra.external.mock;

import java.util.List;

import com.tdy.domain.search.dto.Place;
import com.tdy.infra.external.PoiClient;

/** MOCK POI 검색: TMAP 키가 없으면 빈 목록을 돌려준다 (API.md §2 Place 주석). */
public class MockPoiClient implements PoiClient {
    @Override
    public List<Place> search(String keyword, Double lat, Double lng) {
        return List.of();
    }
}
