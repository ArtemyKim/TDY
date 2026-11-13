package com.tdy.infra.external.kakao;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.client.RestClient;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.tdy.domain.route.dto.PathPoint;
import com.tdy.domain.transit.dto.Itinerary;
import com.tdy.domain.transit.dto.Leg;
import com.tdy.domain.transit.dto.LegPoint;
import com.tdy.domain.transit.service.LegMatcher;
import com.tdy.global.common.GeoUtil;
import com.tdy.global.config.TdyProperties;
import com.tdy.infra.external.TransitClient;

/**
 * 카카오맵 REST API 경로탐색 클라이언트 (v3 기본 경로 제공자).
 *   대중교통: GET https://dapi.kakao.com/v2/routing/publictraffic?start_x&start_y&end_x&end_y   (일 1,000건)
 *   도보    : GET https://dapi.kakao.com/v2/routing/walk?start_x&start_y&end_x&end_y            (일 1,000건, 별도 쿼터)
 *   헤더    : Authorization: KakaoAK {REST API 키}   — 앱의 [카카오맵 → 사용 설정] 이 ON 이어야 403 이 안 난다
 *
 * 한 번의 검색 = 대중교통 1회 + 도보 (출발지→각 경로의 첫 정류장, 마지막 정류장→도착지) 의 서로 다른 쌍마다 1회.
 * 같은 정류장을 쓰는 경로가 많아 보통 4~8회. 도보 API 가 실패하면 직선 + 70m/분 추정으로 대체한다.
 * 파싱은 KakaoTransitParser, DB 노선·정류장 매칭은 LegMatcher.
 */
public class KakaoTransitClient implements TransitClient {

    private static final Logger log = LoggerFactory.getLogger(KakaoTransitClient.class);
    static final String TRANSIT_URL = "https://dapi.kakao.com/v2/routing/publictraffic";
    static final String WALK_URL = "https://dapi.kakao.com/v2/routing/walk";
    /** 이 거리(m) 안이면 도보 구간을 만들지 않는다 (출발지가 정류장 바로 앞) */
    static final int MIN_WALK_M = 30;
    /** 도보 추정 속도 (m/분) — 도보 API 실패 시 */
    static final double WALK_M_PER_MIN = 70;

    private final RestClient rest;
    private final ObjectMapper om;
    private final String key;
    private final LegMatcher matcher;

    public KakaoTransitClient(RestClient rest, ObjectMapper om, TdyProperties props, LegMatcher matcher) {
        this.rest = rest;
        this.om = om;
        this.key = props.getApi().getKakaoRestKey();
        this.matcher = matcher;
    }

    @Override
    public List<Itinerary> searchRoutes(double startLat, double startLng, String startName,
                                        double endLat, double endLng, String endName, String departAt) {
        String res = rest.get()
                .uri(TRANSIT_URL + "?start_x={sx}&start_y={sy}&end_x={ex}&end_y={ey}", startLng, startLat, endLng, endLat)
                .header("Authorization", "KakaoAK " + key)
                .retrieve().body(String.class);
        JsonNode root;
        try {
            root = om.readTree(res);
        } catch (Exception e) {
            throw new IllegalStateException("카카오 경로 응답 파싱 실패", e);
        }
        String status = root.path("status").asText("");
        if (!"OK".equals(status)) {
            if ("NO_RESULTS".equals(status) || "STARTNODES_NULL".equals(status) || "ENDNODES_NULL".equals(status) || "EQUAL_POINTS".equals(status)) {
                log.info("카카오 대중교통 경로 없음: {}", status);
                return List.of();
            }
            throw new IllegalStateException("카카오 대중교통 응답 오류: " + status);
        }
        List<Itinerary> parsed = KakaoTransitParser.parse(root, startName, endName);
        LegPoint origin = new LegPoint(nameOr(startName, "출발지"), null, startLat, startLng);
        LegPoint dest = new LegPoint(nameOr(endName, "도착지"), null, endLat, endLng);
        Map<String, Leg> walkCache = new HashMap<>();
        List<Itinerary> out = new ArrayList<>();
        for (Itinerary it : parsed) {
            List<Leg> legs = matcher.matchAll(it.legs());
            legs = addEndWalks(legs, origin, dest, walkCache);
            int total = it.totalMin();
            // 카카오 totalTime 은 첫·끝 도보를 포함한 값이라 구간 합과 다를 수 있다 → 구간 합이 더 크면 그 값을 쓴다
            int sum = legs.stream().mapToInt(Leg::min).sum();
            out.add(new Itinerary(it.id(), Math.max(total, sum), it.distanceM(), null, it.transfers(), it.fare(), it.fareMax(),
                    Itinerary.firstModeOf(legs), null, legs));
        }
        return out;
    }

    /** 첫 구간 앞(출발지→첫 정류장)과 마지막 구간 뒤(마지막 정류장→도착지)에 도보 구간을 붙인다 */
    List<Leg> addEndWalks(List<Leg> legs, LegPoint origin, LegPoint dest, Map<String, Leg> cache) {
        if (legs.isEmpty()) return legs;
        List<Leg> out = new ArrayList<>(legs.size() + 2);
        Leg first = legs.get(0), last = legs.get(legs.size() - 1);
        if (!first.isWalk() && GeoUtil.distanceM(origin.lat(), origin.lng(), first.from().lat(), first.from().lng()) > MIN_WALK_M) {
            out.add(walkLeg(origin, first.from(), cache));
        }
        out.addAll(legs);
        if (!last.isWalk() && GeoUtil.distanceM(last.to().lat(), last.to().lng(), dest.lat(), dest.lng()) > MIN_WALK_M) {
            out.add(walkLeg(last.to(), dest, cache));
        }
        return out;
    }

    /** 도보 API 호출 (같은 좌표 쌍은 한 검색 안에서 한 번만). 실패하면 직선 */
    Leg walkLeg(LegPoint from, LegPoint to, Map<String, Leg> cache) {
        String k = String.format("%.5f,%.5f>%.5f,%.5f", from.lat(), from.lng(), to.lat(), to.lng());
        Leg cached = cache.get(k);
        if (cached != null) return cached.withEnds(from, to);
        Leg leg;
        try {
            leg = walk(from, to);
        } catch (Exception e) {
            log.debug("카카오 도보 경로 실패, 직선으로 대체: {}", e.toString());
            leg = null;
        }
        if (leg == null) leg = straightWalk(from, to);
        cache.put(k, leg);
        return leg;
    }

    /** GET /v2/routing/walk → WALK Leg. status 가 OK 가 아니면 null */
    Leg walk(LegPoint from, LegPoint to) throws Exception {
        String res = rest.get()
                .uri(WALK_URL + "?start_x={sx}&start_y={sy}&end_x={ex}&end_y={ey}", from.lng(), from.lat(), to.lng(), to.lat())
                .header("Authorization", "KakaoAK " + key)
                .retrieve().body(String.class);
        JsonNode root = om.readTree(res);
        if (!"OK".equals(root.path("status").asText(""))) return null;
        JsonNode route = root.path("route");
        List<PathPoint> pts = new ArrayList<>();
        for (JsonNode legNode : route.path("legs")) {
            for (JsonNode step : legNode.path("steps")) pts.addAll(KakaoTransitParser.points(step.path("path").path("points")));
        }
        if (pts.size() < 2) return null;
        int sec = route.path("properties").path("totalTime").asInt(0);
        int dist = route.path("properties").path("totalDistance").asInt(0);
        return Leg.walk(KakaoTransitParser.roundMin(sec), dist, from, to, pts);
    }

    public static Leg straightWalk(LegPoint from, LegPoint to) {
        int dist = (int) Math.round(GeoUtil.distanceM(from.lat(), from.lng(), to.lat(), to.lng()));
        int min = Math.max(1, (int) Math.round(dist / WALK_M_PER_MIN));
        return Leg.walk(min, dist, from, to, List.of(new PathPoint(from.lat(), from.lng()), new PathPoint(to.lat(), to.lng())));
    }

    private static String nameOr(String s, String dflt) {
        return s == null || s.isBlank() ? dflt : s;
    }

    @Override
    public String sourceName() {
        return "KAKAO";
    }
}
