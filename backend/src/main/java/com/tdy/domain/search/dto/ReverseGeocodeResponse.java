package com.tdy.domain.search.dto;

import com.tdy.domain.stop.dto.Stop;

/** GET /geocode/reverse 응답 (API.md §2): 주소(TMAP 키 없으면 "위도,경도") + 가장 가까운 정류장(없으면 null) */
public record ReverseGeocodeResponse(String address, Stop nearestStop) {
}
