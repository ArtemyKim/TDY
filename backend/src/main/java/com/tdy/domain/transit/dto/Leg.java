package com.tdy.domain.transit.dto;

import java.util.List;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.tdy.domain.route.dto.PathPoint;

/**
 * 경로 구간 (API.md §7 Leg). mode = WALK | BUS | SUBWAY.
 *  - from/to: 끝점(이름·좌표·매칭된 정류장 ID)
 *  - BUS: routes = 이 구간을 갈 수 있는 노선 묶음, representativeIdx = 대표(가장 빨리 오는 매칭 노선, 없으면 0)
 *  - SUBWAY: line, lineColor
 *  - points: 형상 (카카오 path.points / 도보 API / 직선)
 * routeId·number·color·predictedSeat 는 대표 노선에서 파생해 JSON 에도 내보낸다 (프론트 LegList 가 그대로 씀).
 */
@JsonIgnoreProperties(ignoreUnknown = true) // 루틴 스냅샷(JSON)을 다시 읽을 때 파생 필드(routeId 등)는 무시
public record Leg(String mode, int min, Integer distanceM, LegPoint from, LegPoint to, Integer stops, List<PathPoint> points,
                  List<LegRoute> routes, int representativeIdx, String line, String lineColor) {

    public static Leg walk(int min, Integer distanceM, LegPoint from, LegPoint to, List<PathPoint> points) {
        return new Leg("WALK", min, distanceM, from, to, null, points, List.of(), 0, null, null);
    }

    public static Leg bus(int min, Integer distanceM, LegPoint from, LegPoint to, Integer stops, List<PathPoint> points, List<LegRoute> routes) {
        return new Leg("BUS", min, distanceM, from, to, stops, points, routes, 0, null, null);
    }

    public static Leg subway(int min, Integer distanceM, LegPoint from, LegPoint to, Integer stops, List<PathPoint> points, String line, String lineColor) {
        return new Leg("SUBWAY", min, distanceM, from, to, stops, points, List.of(), 0, line, lineColor);
    }

    public Leg withRoutes(List<LegRoute> r, int repIdx) {
        return new Leg(mode, min, distanceM, from, to, stops, points, r, repIdx, line, lineColor);
    }

    public Leg withEnds(LegPoint f, LegPoint t) {
        return new Leg(mode, min, distanceM, f, t, stops, points, routes, representativeIdx, line, lineColor);
    }

    @JsonIgnore public boolean isBus() { return "BUS".equals(mode); }
    @JsonIgnore public boolean isWalk() { return "WALK".equals(mode); }
    @JsonIgnore public boolean isTransit() { return !isWalk(); }

    /** 대표 노선 (BUS 가 아니거나 비어 있으면 null) */
    public LegRoute representative() {
        if (routes == null || routes.isEmpty()) return null;
        int i = representativeIdx >= 0 && representativeIdx < routes.size() ? representativeIdx : 0;
        return routes.get(i);
    }

    @JsonProperty("routeId")
    public String routeId() { LegRoute r = representative(); return r == null ? null : r.routeId(); }

    @JsonProperty("number")
    public String number() { LegRoute r = representative(); return r == null ? null : r.number(); }

    /** 선 색: WALK 회색, BUS 대표 노선 색, SUBWAY 호선 색 */
    @JsonProperty("color")
    public String color() {
        if (isWalk()) return "#5A6B86";
        if (isBus()) { LegRoute r = representative(); return r == null ? "#3D5BAB" : r.color(); }
        return lineColor != null ? lineColor : "#3D5BAB";
    }

    @JsonProperty("predictedSeat")
    public Integer predictedSeat() { LegRoute r = representative(); return r == null ? null : r.predictedSeat(); }
}
