package com.tdy.infra.external.tmap;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.web.client.RestClient;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.tdy.domain.route.dto.PathPoint;
import com.tdy.domain.transit.dto.Itinerary;
import com.tdy.domain.transit.dto.Leg;
import com.tdy.domain.transit.dto.LegPoint;
import com.tdy.domain.transit.dto.LegRoute;
import com.tdy.domain.transit.service.LegMatcher;
import com.tdy.global.config.TdyProperties;
import com.tdy.infra.external.TransitClient;

/**
 * TMAP 대중교통 경로탐색 클라이언트 (EI-08). POST https://apis.openapi.sk.com/transit/routes, 헤더 appKey.
 * 응답 metaData.plan.itineraries[] 를 API.md §7 Itinerary 로 변환한다.
 * BUS/SUBWAY 구간의 DB 노선·정류장 매칭은 카카오와 같은 LegMatcher 를 쓴다. (v3 에서는 tdy.transit.provider=tmap 일 때만 사용)
 */
public class TmapTransitClient implements TransitClient {

    private static final Logger log = LoggerFactory.getLogger(TmapTransitClient.class);
    private static final String URL = "https://apis.openapi.sk.com/transit/routes";

    private final RestClient rest;
    private final ObjectMapper om;
    private final String appKey;
    private final LegMatcher matcher;

    public TmapTransitClient(RestClient rest, ObjectMapper om, TdyProperties props, LegMatcher matcher) {
        this.rest = rest;
        this.om = om;
        this.appKey = props.getApi().getTmapKey();
        this.matcher = matcher;
    }

    @Override
    public List<Itinerary> searchRoutes(double startLat, double startLng, String startName,
                                        double endLat, double endLng, String endName, String departAt) {
        Map<String, Object> body = Map.of(
                "startX", String.valueOf(startLng), "startY", String.valueOf(startLat),
                "endX", String.valueOf(endLng), "endY", String.valueOf(endLat),
                "lang", 0, "format", "json", "count", 5);
        String res = rest.post().uri(URL)
                .header("appKey", appKey)
                .contentType(MediaType.APPLICATION_JSON)
                .body(body)
                .retrieve().body(String.class);
        try {
            JsonNode root = om.readTree(res);
            List<Itinerary> out = new ArrayList<>();
            int n = 0;
            for (JsonNode it : root.path("metaData").path("plan").path("itineraries")) {
                out.add(toItinerary("tmap-" + (++n), it, startName, endName));
            }
            return out;
        } catch (Exception e) {
            log.warn("TMAP 경로 응답 파싱 실패: {}", res != null && res.length() > 200 ? res.substring(0, 200) : res);
            throw new IllegalStateException("TMAP 경로 응답 파싱 실패", e);
        }
    }

    private Itinerary toItinerary(String id, JsonNode it, String startName, String endName) {
        List<Leg> legs = new ArrayList<>();
        int idx = 0, last = it.path("legs").size();
        for (JsonNode l : it.path("legs")) {
            idx++;
            String mode = l.path("mode").asText("WALK");
            if (!mode.equals("WALK") && !mode.equals("BUS") && !mode.equals("SUBWAY")) mode = "BUS";
            int min = (int) Math.round(l.path("sectionTime").asInt(0) / 60.0);
            String route = l.path("route").asText(null);           // "간선:1004" 또는 "수도권5호선"
            String number = null, type = null, line = null;
            if (route != null) {
                if (mode.equals("BUS")) {
                    number = route.contains(":") ? route.substring(route.indexOf(':') + 1) : route;
                    type = route.contains(":") ? route.substring(0, route.indexOf(':')) : "";
                } else if (mode.equals("SUBWAY")) {
                    line = route.replace("수도권", "");
                }
            }
            String color = l.hasNonNull("routeColor") ? "#" + l.path("routeColor").asText() : null;
            List<PathPoint> pts = new ArrayList<>();
            // WALK: steps[].linestring, BUS/SUBWAY: passShape.linestring ("lng,lat lng,lat ...")
            if (l.has("passShape")) addLine(pts, l.path("passShape").path("linestring").asText(""));
            for (JsonNode step : l.path("steps")) addLine(pts, step.path("linestring").asText(""));
            Integer stops = l.has("passStopList") ? l.path("passStopList").path("stationList").size() : null;
            String fromName = l.path("start").path("name").asText(null);
            String toName = l.path("end").path("name").asText(null);
            if (idx == 1 && startName != null && (fromName == null || fromName.isBlank() || "출발지".equals(fromName))) fromName = startName;
            if (idx == last && endName != null && (toName == null || toName.isBlank() || "도착지".equals(toName))) toName = endName;
            LegPoint from = new LegPoint(fromName, null, l.path("start").path("lat").asDouble(), l.path("start").path("lon").asDouble());
            LegPoint to = new LegPoint(toName, null, l.path("end").path("lat").asDouble(), l.path("end").path("lon").asDouble());
            int dist = l.path("distance").asInt(0);
            if (mode.equals("BUS")) {
                legs.add(Leg.bus(min, dist, from, to, stops, pts, List.of(LegRoute.unmatched(number == null ? "" : number, type))));
            } else if (mode.equals("SUBWAY")) {
                legs.add(Leg.subway(min, dist, from, to, stops, pts, line, color));
            } else {
                legs.add(Leg.walk(min, dist, from, to, pts));
            }
        }
        legs = matcher.matchAll(legs);
        return new Itinerary(id, (int) Math.round(it.path("totalTime").asInt(0) / 60.0), it.path("totalDistance").asInt(0), null,
                it.path("transferCount").asInt(0), it.path("fare").path("regular").path("totalFare").asInt(0), null,
                Itinerary.firstModeOf(legs), null, legs);
    }

    private static void addLine(List<PathPoint> pts, String linestring) {
        if (linestring == null || linestring.isBlank()) return;
        for (String pair : linestring.trim().split("\\s+")) {
            String[] xy = pair.split(",");
            if (xy.length == 2) {
                try {
                    pts.add(new PathPoint(Double.parseDouble(xy[1]), Double.parseDouble(xy[0])));
                } catch (NumberFormatException ignore) { /* 잘못된 좌표는 건너뜀 */ }
            }
        }
    }

    @Override
    public String sourceName() {
        return "TMAP";
    }
}
