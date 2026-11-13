package com.tdy.infra.external.kakao;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.fasterxml.jackson.databind.JsonNode;
import com.tdy.domain.route.dto.PathPoint;
import com.tdy.domain.transit.dto.Itinerary;
import com.tdy.domain.transit.dto.Leg;
import com.tdy.domain.transit.dto.LegPoint;
import com.tdy.domain.transit.dto.LegRoute;

/**
 * 카카오맵 대중교통 경로 응답(GET /v2/routing/publictraffic) → Itinerary 변환. Spring 없이 쓰는 순수 파서 (단위 테스트 대상).
 *
 * 응답 모양 (docs/kakao 샘플 기준):
 *   routes[].properties { type BUS|SUBWAY|BUS_AND_SUBWAY, totalTime(초), totalDistance(m), transfers, fare {value | min,max} }
 *   routes[].steps[].properties { type BUS|SUBWAY|WALKING, time, distance, guidance, stops[{name}], vehicles[{name,type}] }
 *   routes[].steps[].path.points [[x(경도), y(위도)], ...]
 * 특징
 *   - 도보는 "환승 도보"만 WALKING step 으로 온다. 출발지→첫 정류장, 마지막 정류장→도착지 도보는 없다 (KakaoTransitClient 가 도보 API 로 붙임)
 *   - 정류장 좌표·ID 없음: 승·하차 좌표는 형상의 첫/끝 점을 쓴다
 *   - vehicles 에 같은 호선이 중복으로 오기도 한다 (5호선, 5호선) → 이름 기준 중복 제거
 *   - 노선 이름 꼬리표 "8641(평일)" 은 표시용으로 그대로 두고, DB 매칭 때만 LegMatcher 가 떼어낸다
 */
public final class KakaoTransitParser {

    private KakaoTransitParser() {}

    public static List<Itinerary> parse(JsonNode root, String startName, String endName) {
        List<Itinerary> out = new ArrayList<>();
        if (!"OK".equals(root.path("status").asText(""))) return out;
        int n = 0;
        for (JsonNode r : root.path("routes")) {
            n++;
            JsonNode p = r.path("properties");
            List<Leg> legs = new ArrayList<>();
            for (JsonNode s : r.path("steps")) {
                Leg l = toLeg(s);
                if (l != null) legs.add(l);
            }
            if (legs.isEmpty()) continue;
            JsonNode fare = p.path("fare");
            int fareMin = fare.has("value") ? fare.path("value").asInt(0) : fare.path("min").asInt(0);
            Integer fareMax = fare.has("max") ? fare.path("max").asInt() : null;
            out.add(new Itinerary("kakao-" + n, roundMin(p.path("totalTime").asInt(0)), p.path("totalDistance").asInt(0), null,
                    p.path("transfers").asInt(0), fareMin, fareMax, Itinerary.firstModeOf(legs), null, legs));
        }
        return out;
    }

    static Leg toLeg(JsonNode step) {
        JsonNode p = step.path("properties");
        String type = p.path("type").asText("");
        List<PathPoint> pts = points(step.path("path").path("points"));
        if (pts.isEmpty()) return null;
        int min = roundMin(p.path("time").asInt(0));
        int dist = p.path("distance").asInt(0);
        List<String> stopNames = new ArrayList<>();
        for (JsonNode s : p.path("stops")) stopNames.add(s.path("name").asText(""));
        String fromName = stopNames.isEmpty() ? "" : stopNames.get(0);
        String toName = stopNames.isEmpty() ? "" : stopNames.get(stopNames.size() - 1);
        LegPoint from = new LegPoint(fromName, null, pts.get(0).getLat(), pts.get(0).getLng());
        LegPoint to = new LegPoint(toName, null, pts.get(pts.size() - 1).getLat(), pts.get(pts.size() - 1).getLng());
        Integer stops = stopNames.size() >= 2 ? stopNames.size() - 1 : null; // 승차 정류장 제외 "n개 정류장"

        switch (type) {
            case "WALKING":
                return Leg.walk(min, dist, from, to, pts);
            case "BUS": {
                Map<String, LegRoute> routes = new LinkedHashMap<>();
                for (JsonNode v : p.path("vehicles")) {
                    String name = v.path("name").asText("");
                    if (!name.isEmpty()) routes.putIfAbsent(name, LegRoute.unmatched(name, v.path("type").asText("")));
                }
                return Leg.bus(min, dist, from, to, stops, pts, new ArrayList<>(routes.values()));
            }
            case "SUBWAY": {
                String line = null;
                for (JsonNode v : p.path("vehicles")) { line = v.path("name").asText(null); if (line != null) break; }
                return Leg.subway(min, dist, from, to, stops, pts, line, null);
            }
            default:
                return null;
        }
    }

    /** [[x,y],...] → PathPoint(lat=y, lng=x) */
    static List<PathPoint> points(JsonNode arr) {
        List<PathPoint> pts = new ArrayList<>();
        for (JsonNode xy : arr) {
            if (xy.size() < 2) continue;
            pts.add(new PathPoint(xy.get(1).asDouble(), xy.get(0).asDouble()));
        }
        return pts;
    }

    /** 초 → 분 (반올림, 최소 1분; 0초는 0) */
    static int roundMin(int sec) {
        if (sec <= 0) return 0;
        return Math.max(1, (int) Math.round(sec / 60.0));
    }
}
