package com.tdy.domain.transit.dto;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.tdy.domain.bus.dto.Arrival;
import com.tdy.domain.route.dto.Route;

/**
 * BUS 구간을 갈 수 있는 노선 하나 (API.md §7 LegRoute). 카카오는 같은 구간을 가는 노선을 묶어 주므로 Leg.routes 에 여러 개가 들어간다.
 *  - routeId/fromStopId/toStopId/fromSeq/toSeq: 우리 DB 에 매칭됐을 때만 (LegMatcher). 못 찾으면 null → 실시간·좌석 없음
 *  - arrival/predictedSeat: 승차 정류장 기준 실시간 도착정보 (TransitService 가 채움)
 *  - color: 배지 색 (DESIGN.md §2 유형별 색)
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record LegRoute(String routeId, String number, String type, String typeGroup, String color,
                       String fromStopId, String toStopId, Integer fromSeq, Integer toSeq,
                       Arrival arrival, Integer predictedSeat) {

    /** 매칭 전(번호·유형만 아는) 노선 */
    public static LegRoute unmatched(String number, String type) {
        return new LegRoute(null, number, type, Route.typeGroupOf(type), colorOf(type), null, null, null, null, null, null);
    }

    public LegRoute matched(String routeId, String fromStopId, String toStopId, Integer fromSeq, Integer toSeq) {
        return new LegRoute(routeId, number, type, typeGroup, color, fromStopId, toStopId, fromSeq, toSeq, arrival, predictedSeat);
    }

    public LegRoute withArrival(Arrival a) {
        return new LegRoute(routeId, number, type, typeGroup, color, fromStopId, toStopId, fromSeq, toSeq, a,
                a != null && a.predictedSeat() != null ? a.predictedSeat() : predictedSeat);
    }

    @JsonIgnore
    public boolean isMatched() {
        return routeId != null;
    }

    /** 노선 유형 → 배지 색 (DESIGN.md §2): 광역·직행·급행·공항·시외 red, 간선 blue, 지선·일반·마을·농어촌 green, 순환·따복 yellow, 심야 blue */
    public static String colorOf(String type) {
        if (type == null) return "#3D5BAB";
        if (type.contains("순환") || type.contains("따복")) return "#F2B705";
        if ("EXPRESS".equals(Route.typeGroupOf(type))) return "#E8352B";
        if (type.contains("간선") || type.contains("심야")) return "#3D5BAB";
        return "#3CB44B";
    }
}
