package com.tdy.infra.external.mock;

import com.tdy.infra.external.GeocodeClient;

/** MOCK 역지오코딩: 항상 null → SearchService 가 "위도,경도" 를 주소로 쓴다. */
public class MockGeocodeClient implements GeocodeClient {
    @Override
    public String reverse(double lat, double lng) {
        return null;
    }
}
