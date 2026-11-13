package com.tdy.infra.external.kakao;

import java.util.ArrayList;
import java.util.List;
import java.util.StringJoiner;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.client.RestClient;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.tdy.domain.route.dto.PathPoint;
import com.tdy.global.common.GeoUtil;
import com.tdy.global.config.TdyProperties;
import com.tdy.infra.external.WalkRouteClient;

/**
 * 카카오맵 도보 경로 조회 (GET https://dapi.kakao.com/v2/routing/walk) 로 경유지들을 보행로를 따라 잇는다.
 *   start_x/start_y, end_x/end_y 필수, via_x/via_y 는 쉼표 구분 최대 5개 (x=경도, y=위도). 헤더 Authorization: KakaoAK {REST 키}
 *   응답 route.legs[].steps[].path.points = [[x,y], …]
 * 경유지가 7개(출발+5+도착)보다 많으면 6점씩 끊어 여러 번 부르고 이어 붙인다 (9.5km 행진 8개 지점 → 2번).
 * 한 조각이 실패하면 그 조각만 직선으로 대체해서 전체 선은 끊기지 않게 한다. 일 1,000건 쿼터는 대중교통 도보 구간과 공유.
 */
public class KakaoWalkRouteClient implements WalkRouteClient {

    private static final Logger log = LoggerFactory.getLogger(KakaoWalkRouteClient.class);
    static final String WALK_URL = "https://dapi.kakao.com/v2/routing/walk";
    static final int MAX_VIA = 5;

    private final RestClient rest;
    private final ObjectMapper om;
    private final String key;

    public KakaoWalkRouteClient(RestClient rest, ObjectMapper om, TdyProperties props) {
        this.rest = rest;
        this.om = om;
        this.key = props.getApi().getKakaoRestKey();
    }

    @Override
    public List<PathPoint> route(List<PathPoint> waypoints) {
        if (waypoints == null || waypoints.size() < 2) return List.of();
        List<PathPoint> out = new ArrayList<>();
        int i = 0;
        while (i < waypoints.size() - 1) {
            int end = Math.min(i + MAX_VIA + 1, waypoints.size() - 1); // 이 조각의 마지막 인덱스 (출발 + via 최대 5 + 도착)
            List<PathPoint> chunk = waypoints.subList(i, end + 1);
            List<PathPoint> seg;
            try {
                seg = call(chunk);
            } catch (Exception e) {
                log.debug("카카오 도보 경로 실패 ({}점 조각), 직선으로 대체: {}", chunk.size(), e.toString());
                seg = List.of();
            }
            if (seg.size() < 2) seg = new ArrayList<>(chunk); // 직선 대체
            append(out, seg);
            i = end;
        }
        return out;
    }

    private List<PathPoint> call(List<PathPoint> pts) throws Exception {
        PathPoint s = pts.get(0), e = pts.get(pts.size() - 1);
        StringBuilder url = new StringBuilder(WALK_URL)
                .append("?start_x=").append(s.getLng()).append("&start_y=").append(s.getLat())
                .append("&end_x=").append(e.getLng()).append("&end_y=").append(e.getLat())
                .append("&route_mode=BROAD_FIRST");
        if (pts.size() > 2) {
            StringJoiner vx = new StringJoiner(","), vy = new StringJoiner(",");
            for (PathPoint p : pts.subList(1, pts.size() - 1)) { vx.add(String.valueOf(p.getLng())); vy.add(String.valueOf(p.getLat())); }
            url.append("&via_x=").append(vx).append("&via_y=").append(vy);
        }
        String res = rest.get().uri(url.toString()).header("Authorization", "KakaoAK " + key).retrieve().body(String.class);
        JsonNode root = om.readTree(res);
        String status = root.path("status").asText("");
        if (!"OK".equals(status)) {
            log.debug("카카오 도보 경로 status={}", status);
            return List.of();
        }
        List<PathPoint> out = new ArrayList<>();
        for (JsonNode leg : root.path("route").path("legs")) {
            for (JsonNode step : leg.path("steps")) out.addAll(KakaoTransitParser.points(step.path("path").path("points")));
        }
        return out;
    }

    /** 이어 붙일 때 경계의 같은 점은 한 번만 */
    private static void append(List<PathPoint> out, List<PathPoint> seg) {
        for (PathPoint p : seg) {
            if (!out.isEmpty()) {
                PathPoint last = out.get(out.size() - 1);
                if (GeoUtil.distanceM(last.getLat(), last.getLng(), p.getLat(), p.getLng()) < 1) continue;
            }
            out.add(p);
        }
    }
}
