package com.tdy.domain.transit.service;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.springframework.stereotype.Component;

import com.tdy.domain.route.dto.Route;
import com.tdy.domain.route.dto.RouteStop;
import com.tdy.domain.route.mapper.RouteMapper;
import com.tdy.domain.stop.dto.Station;
import com.tdy.domain.stop.mapper.StationMapper;
import com.tdy.domain.transit.dto.Leg;
import com.tdy.domain.transit.dto.LegPoint;
import com.tdy.domain.transit.dto.LegRoute;
import com.tdy.global.common.GeoUtil;

/**
 * 외부 경로 API(카카오)가 준 구간을 우리 DB 의 노선·정류장에 맞춘다 (실시간 위치·좌석 예측·이례상황을 붙이기 위해).
 *
 * 카카오는 노선 ID·정류장 ID·정류장 좌표를 주지 않고 "번호 + 정류장 이름 + 형상 좌표"만 준다. 번호는 경기도 전역에서 중복되고
 * (70번 8개, 88번 12개 …) 정류장 이름은 우리 데이터와 다르게 적혀 있어(고촌역↔고촌, 충정로역(중)↔충정로역) 이름 일치는 쓰지 않는다.
 *   BUS  : 번호(괄호 꼬리표 제거) 정확 일치 노선들 중, 형상 첫 점 반경 MATCH_RADIUS_M 안에 정류장이 있고 끝 점 반경 안에도 정류장이 있으며
 *          승차 순번 < 하차 순번인 노선 → 그 노선의 가장 가까운 정류장을 승·하차 정류장(stopId/seq)으로. 여러 노선이 맞으면 가까운 순.
 *   SUBWAY: 호선명으로 stations 를 찾아 첫/끝 점에 가장 가까운 역 → stationId, lineColor. 역이 없으면 이름·좌표만 유지
 * 못 찾은 노선은 LegRoute.routeId = null 로 남긴다 (형상·시간만 표시).
 */
@Component
public class LegMatcher {

    /** 형상 끝점과 정류장 사이 허용 거리 (m) — 카카오 형상 점이 정류장 바로 옆은 아니라서 넉넉히 */
    public static final int MATCH_RADIUS_M = 250;

    /** 카카오 호선명 → 우리 stations.line 표기 */
    private static final Map<String, String> LINE_ALIAS = Map.of(
            "김포골드", "김포골드라인", "공항철도", "공항철도", "경의중앙", "경의중앙선", "수인분당", "수인분당선");

    /** stations 에 없는 호선의 배지 색 (수도권 노선색 공식값) */
    private static final Map<String, String> LINE_COLORS = Map.ofEntries(
            Map.entry("1호선", "#0052A4"), Map.entry("2호선", "#00A84D"), Map.entry("3호선", "#EF7C1C"), Map.entry("4호선", "#00A5DE"),
            Map.entry("5호선", "#996CAC"), Map.entry("6호선", "#CD7C2F"), Map.entry("7호선", "#747F00"), Map.entry("8호선", "#E6186C"),
            Map.entry("9호선", "#BDB092"), Map.entry("김포골드라인", "#A17800"), Map.entry("공항철도", "#0090D2"), Map.entry("경의중앙선", "#77C4A3"),
            Map.entry("신분당선", "#D4003B"), Map.entry("수인분당선", "#FABE00"), Map.entry("경춘선", "#0C8E72"), Map.entry("서해선", "#81A914"),
            Map.entry("우이신설선", "#B0CE18"), Map.entry("신림선", "#6789CA"), Map.entry("GTX-A", "#9A6292"));

    private final RouteMapper routeMapper;
    private final StationMapper stationMapper;

    public LegMatcher(RouteMapper routeMapper, StationMapper stationMapper) {
        this.routeMapper = routeMapper;
        this.stationMapper = stationMapper;
    }

    /** 경로의 BUS/SUBWAY 구간을 모두 매칭한 새 Leg 목록 */
    public List<Leg> matchAll(List<Leg> legs) {
        List<Leg> out = new ArrayList<>(legs.size());
        for (Leg l : legs) out.add(l.isBus() ? matchBus(l) : "SUBWAY".equals(l.mode()) ? matchSubway(l) : l);
        return out;
    }

    public Leg matchBus(Leg leg) {
        if (leg.from() == null || leg.to() == null) return leg;
        List<LegRoute> routes = new ArrayList<>();
        Set<String> seen = new HashSet<>(); // "70(출근)" 과 "70" 처럼 같은 노선으로 매칭되는 중복 제거
        LegPoint from = leg.from(), to = leg.to();
        for (LegRoute r : leg.routes()) {
            Match m = matchRoute(r.number(), leg.from(), leg.to());
            if (m == null) { routes.add(r); continue; }
            if (!seen.add(m.route.getRouteId())) continue;
            routes.add(r.matched(m.route.getRouteId(), m.from.getStopId(), m.to.getStopId(), m.from.getSeq(), m.to.getSeq()));
            // 구간의 승·하차 정류장 ID 는 첫 매칭 노선 기준 (같은 정류장을 쓰는 노선 묶음이므로 대부분 같다)
            if (from.stopId() == null) from = from.withStop(m.from.getStopId());
            if (to.stopId() == null) to = to.withStop(m.to.getStopId());
        }
        return leg.withRoutes(routes, leg.representativeIdx()).withEnds(from, to);
    }

    private record Match(Route route, RouteStop from, RouteStop to, double score) {}

    /** 번호 + 승·하차 좌표로 노선 하나 고르기. 없으면 null */
    Match matchRoute(String number, LegPoint from, LegPoint to) {
        String n = normalizeNumber(number);
        if (n.isEmpty()) return null;
        List<Route> cands;
        try {
            cands = routeMapper.findByExactNumber(n);
        } catch (Exception e) {
            return null;
        }
        Match best = null;
        for (Route route : cands) {
            List<RouteStop> stops = routeMapper.findStops(route.getRouteId());
            RouteStop a = nearest(stops, from.lat(), from.lng(), null);
            if (a == null) continue;
            RouteStop b = nearest(stops, to.lat(), to.lng(), a.getSeq()); // 승차 순번 이후에서만 하차 정류장 찾기
            if (b == null) continue;
            double score = GeoUtil.distanceM(from.lat(), from.lng(), a.getLat(), a.getLng())
                    + GeoUtil.distanceM(to.lat(), to.lng(), b.getLat(), b.getLng());
            if (best == null || score < best.score) best = new Match(route, a, b, score);
        }
        return best;
    }

    /** 반경 안에서 가장 가까운 정류장. afterSeq 가 있으면 그 순번보다 뒤의 정류장만 */
    static RouteStop nearest(List<RouteStop> stops, double lat, double lng, Integer afterSeq) {
        RouteStop best = null;
        double bestD = MATCH_RADIUS_M;
        for (RouteStop s : stops) {
            if (s.getLat() == null || s.getLng() == null) continue;
            if (afterSeq != null && s.getSeq() != null && s.getSeq() <= afterSeq) continue;
            double d = GeoUtil.distanceM(lat, lng, s.getLat(), s.getLng());
            if (d < bestD) { bestD = d; best = s; }
        }
        return best;
    }

    /** "8641(평일)" → "8641", "서울02(평일 출근)" → "서울02", "N62(심야)" → "N62" */
    public static String normalizeNumber(String number) {
        if (number == null) return "";
        String n = number.trim();
        int p = n.indexOf('(');
        if (p > 0) n = n.substring(0, p);
        return n.trim();
    }

    public Leg matchSubway(Leg leg) {
        if (leg.line() == null) return leg;
        String line = LINE_ALIAS.getOrDefault(leg.line(), leg.line());
        String fallbackColor = LINE_COLORS.getOrDefault(line, leg.lineColor());
        List<Station> stations;
        try {
            stations = stationMapper.findByLine(line);
        } catch (Exception e) {
            stations = List.of();
        }
        if (stations.isEmpty()) {
            return new Leg(leg.mode(), leg.min(), leg.distanceM(), leg.from(), leg.to(), leg.stops(), leg.points(), leg.routes(), 0, line, fallbackColor);
        }
        String color = stations.get(0).getLineColor() != null ? stations.get(0).getLineColor() : fallbackColor;
        LegPoint from = leg.from(), to = leg.to();
        Station a = from == null ? null : nearestStation(stations, from.lat(), from.lng());
        Station b = to == null ? null : nearestStation(stations, to.lat(), to.lng());
        if (a != null) from = from.withStop(a.getStationId());
        if (b != null) to = to.withStop(b.getStationId());
        return new Leg(leg.mode(), leg.min(), leg.distanceM(), from, to, leg.stops(), leg.points(), leg.routes(), 0, line, color);
    }

    private static Station nearestStation(List<Station> stations, double lat, double lng) {
        Station best = null;
        double bestD = 600; // 역은 출구·승강장 차이가 커서 반경을 넓게
        for (Station s : stations) {
            if (s.getLat() == null || s.getLng() == null) continue;
            double d = GeoUtil.distanceM(lat, lng, s.getLat(), s.getLng());
            if (d < bestD) { bestD = d; best = s; }
        }
        return best;
    }
}
