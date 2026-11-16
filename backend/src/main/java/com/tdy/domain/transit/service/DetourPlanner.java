package com.tdy.domain.transit.service;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Function;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import com.tdy.domain.incident.model.IncidentImpact;
import com.tdy.domain.route.dto.PathPoint;
import com.tdy.domain.stop.dto.Station;
import com.tdy.domain.stop.service.StopService;
import com.tdy.domain.transit.dto.Itinerary;
import com.tdy.domain.transit.dto.Leg;
import com.tdy.domain.transit.dto.LegPoint;
import com.tdy.domain.transit.dto.LegRoute;
import com.tdy.global.common.GeoUtil;
import com.tdy.infra.external.TransitClient;
import com.tdy.infra.external.WalkRouteClient;

/**
 * 이례상황(집회·공사·사고 구간)을 피하는 경로 추천 (FR-11 확장).
 *
 * 카카오 대중교통 API 에는 "이 구간을 피해 달라"는 옵션이 없어서 두 단계로 우회를 만든다.
 *  1) {@link #prioritize}: 받은 후보 중 이례상황 구간을 지나지 않는 경로를 앞으로 올리고, 그중 첫 경로에 "우회 추천" 태그.
 *     (걸린 경로가 하나도 없으면 태그를 달지 않는다 — 평소 화면은 그대로)
 *  2) {@link #viaNearestStation}: 후보가 전부 걸렸을 때만, 출발지 근처 지하철역까지 걸어가서 거기서 다시 찾는다.
 *     이례상황은 도로 쪽 사건이라 지하철로 시작하는 경로가 피해 가는 경우가 많다. 걸리지 않는 결과만 "우회 추천"으로 붙인다.
 *
 * 추가 호출은 2)에서만 생긴다 (대중교통 1건 + 도보 1건). 실패하면 조용히 빈 목록 — 원래 후보가 그대로 나간다.
 */
@Service
public class DetourPlanner {

    private static final Logger log = LoggerFactory.getLogger(DetourPlanner.class);

    /** 경로 카드 태그. 프론트 tagStyle 에도 같은 글자가 있다 */
    public static final String TAG = "우회 추천";
    /** 출발지에서 이 거리 안의 지하철역을 우회 출발점 후보로 (걸어갈 만한 거리) */
    static final int STATION_RADIUS_M = 1200;
    /** 출발지가 역과 이보다 가까우면 카카오가 이미 지하철 경로를 줬을 테니 다시 찾지 않는다 */
    static final int ALREADY_AT_STATION_M = 150;
    /** 도보 속도 (분당 m, 약 4 km/h) */
    static final int WALK_M_PER_MIN = 67;
    /** 우회 후보 최대 개수 */
    static final int MAX_DETOURS = 2;

    private final StopService stopService;
    private final WalkRouteClient walkRouteClient;

    public DetourPlanner(StopService stopService, WalkRouteClient walkRouteClient) {
        this.stopService = stopService;
        this.walkRouteClient = walkRouteClient;
    }

    /** 이 경로의 버스 구간(승차~하차 순번)에 걸리는 이례상황이 하나라도 있는가. 순번을 모르는 구간은 보수적으로 "걸림" */
    public static boolean hits(Itinerary it, List<IncidentImpact> impacts) {
        if (impacts == null || impacts.isEmpty()) return false;
        for (Leg l : it.legs()) {
            for (LegRoute lr : l.routes()) {
                if (lr.routeId() == null) continue;
                for (IncidentImpact i : impacts) {
                    if ("CROWD".equals(i.getKind())) continue; // 인파는 승차 혼잡 안내만 — 경로를 바꿀 근거로 쓰지 않는다
                    if (!lr.routeId().equals(i.getRouteId())) continue;
                    if (lr.fromSeq() == null || lr.toSeq() == null || i.overlaps(lr.fromSeq(), lr.toSeq())) return true;
                }
            }
        }
        return false;
    }

    /**
     * 걸리지 않는 경로를 앞으로 (각 그룹 안의 순서는 유지). 걸린 경로가 있을 때만 첫 번째 안전한 경로에 "우회 추천" 태그를 붙인다.
     * 기존 태그(최소 환승 등)는 그 경로에서만 "우회 추천"으로 바뀐다.
     */
    public static List<Itinerary> prioritize(List<Itinerary> list, List<IncidentImpact> impacts) {
        if (list.isEmpty() || impacts == null || impacts.isEmpty()) return list;
        List<Itinerary> safe = new ArrayList<>(), hit = new ArrayList<>();
        for (Itinerary it : list) (hits(it, impacts) ? hit : safe).add(it);
        if (hit.isEmpty() || safe.isEmpty()) return list;
        safe.set(0, safe.get(0).withTag(TAG));
        safe.addAll(hit);
        return safe;
    }

    /**
     * 출발지 근처 지하철역(가까운 순 2곳)에서 도착지까지 다시 찾고, 출발지→역 도보 구간을 앞에 붙인다.
     * 이례상황에 걸리지 않는 결과만 돌려준다 (각 역에서 첫 안전 경로 하나씩, 최대 MAX_DETOURS).
     *
     * @param impactsFor 노선 ID 목록 → 걸린 이례상황 (IncidentService.impactsForRoutes)
     */
    public List<Itinerary> viaNearestStation(TransitClient client, double startLat, double startLng, String startName,
                                             double endLat, double endLng, String endName, String departAt,
                                             Function<List<String>, List<IncidentImpact>> impactsFor) {
        List<Station> stations;
        try {
            stations = stopService.nearbyStations(startLat, startLng, STATION_RADIUS_M);
        } catch (Exception e) {
            log.debug("[우회] 주변 지하철역 조회 실패: {}", e.toString());
            return List.of();
        }
        List<Itinerary> out = new ArrayList<>();
        Set<String> usedNames = new LinkedHashSet<>();
        int n = 0;
        for (Station s : stations) {
            if (s.getLat() == null || s.getLng() == null || !usedNames.add(s.getName())) continue; // 환승역은 노선별로 여러 줄 — 이름당 한 번
            if (usedNames.size() > 2) break;
            double dist = GeoUtil.distanceM(startLat, startLng, s.getLat(), s.getLng());
            if (dist < ALREADY_AT_STATION_M) continue;
            List<Itinerary> found;
            try {
                found = client.searchRoutes(s.getLat(), s.getLng(), s.getName(), endLat, endLng, endName, departAt);
            } catch (Exception e) {
                log.debug("[우회] {} 출발 경로탐색 실패: {}", s.getName(), e.toString());
                continue;
            }
            for (Itinerary it : found) {
                if (!it.hasSubway()) continue; // 역에서 출발하는데 버스만 타는 경로는 원래 후보와 다를 게 없다
                List<IncidentImpact> impacts = impactsFor.apply(routeIdsOf(it));
                if (hits(it, impacts)) continue;
                out.add(prependWalk(it, startLat, startLng, startName, s, dist, "detour-" + (++n)));
                break; // 역마다 안전한 경로 하나
            }
            if (out.size() >= MAX_DETOURS) break;
        }
        if (!out.isEmpty()) log.info("[우회] 이례상황을 피하는 경로 {}건 추가 (출발지 근처 지하철역 경유)", out.size());
        return out;
    }

    static List<String> routeIdsOf(Itinerary it) {
        List<String> ids = new ArrayList<>();
        for (Leg l : it.legs()) for (LegRoute r : l.routes()) if (r.routeId() != null && !ids.contains(r.routeId())) ids.add(r.routeId());
        return ids;
    }

    /** 출발지 → 역 도보 구간을 맨 앞에 붙인 새 경로. 형상은 카카오 도보 API, 실패하면 직선 */
    private Itinerary prependWalk(Itinerary it, double startLat, double startLng, String startName, Station s, double distM, String id) {
        int walkMin = Math.max(1, (int) Math.ceil(distM / WALK_M_PER_MIN));
        List<PathPoint> pts = List.of();
        try {
            pts = walkRouteClient.route(List.of(new PathPoint(startLat, startLng), new PathPoint(s.getLat(), s.getLng())));
        } catch (Exception e) {
            log.debug("[우회] 도보 형상 실패: {}", e.toString());
        }
        if (pts == null || pts.size() < 2) pts = List.of(new PathPoint(startLat, startLng), new PathPoint(s.getLat(), s.getLng()));
        LegPoint from = new LegPoint(startName != null ? startName : "출발지", null, startLat, startLng);
        LegPoint to = new LegPoint(s.getName(), s.getStationId(), s.getLat(), s.getLng());
        List<Leg> legs = new ArrayList<>();
        legs.add(Leg.walk(walkMin, (int) Math.round(distM), from, to, pts));
        legs.addAll(it.legs());
        return new Itinerary(id, it.totalMin() + walkMin, it.distanceM() + (int) Math.round(distM), null, it.transfers(),
                it.fare(), it.fareMax(), Itinerary.firstModeOf(legs), TAG, legs);
    }
}
