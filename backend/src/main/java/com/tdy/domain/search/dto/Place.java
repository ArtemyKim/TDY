package com.tdy.domain.search.dto;

/** 장소 검색 결과 (API.md §2 Place). TMAP POI, 키 없으면 []. */
public record Place(String name, String address, Double lat, Double lng) {
}
