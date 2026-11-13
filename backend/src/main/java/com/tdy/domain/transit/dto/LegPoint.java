package com.tdy.domain.transit.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/**
 * 구간의 끝점 (API.md §7 LegPoint). 승·하차 정류장(또는 역)과 출발지·도착지.
 * stopId 는 우리 DB 정류장/역에 매칭됐을 때만 채워진다 (카카오는 정류장 ID 를 주지 않아 좌표+노선으로 찾는다). lat/lng 는 항상 있다.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record LegPoint(String name, String stopId, double lat, double lng) {

    public LegPoint withStop(String stopId) {
        return new LegPoint(name, stopId, lat, lng);
    }
}
