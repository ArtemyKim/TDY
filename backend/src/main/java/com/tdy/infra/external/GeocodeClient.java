package com.tdy.infra.external;

/**
 * 역지오코딩(좌표 → 주소) 클라이언트 인터페이스 (API.md §2 /geocode/reverse, "지도에서 직접 찍기").
 * tdy.api.search-provider 에 따라 KakaoGeocodeClient 또는 TmapGeocodeClient, 키가 없으면 MockGeocodeClient(null → 서비스가 "위도,경도" 문자열로 대체).
 */
public interface GeocodeClient {

    /** 주소 문자열. 못 찾으면 null */
    String reverse(double lat, double lng);
}
