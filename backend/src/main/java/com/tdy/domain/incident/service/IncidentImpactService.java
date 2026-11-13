package com.tdy.domain.incident.service;

import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.TreeSet;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.tdy.domain.incident.mapper.IncidentMapper;
import com.tdy.domain.incident.model.Geometry;
import com.tdy.domain.incident.model.Incident;
import com.tdy.domain.incident.model.IncidentRouteRow;
import com.tdy.domain.route.dto.PathPoint;
import com.tdy.domain.route.dto.RouteStop;
import com.tdy.domain.route.mapper.RouteMapper;
import com.tdy.global.common.GeoUtil;
import com.tdy.global.common.TimeUtil;

/**
 * 이례상황 ↔ 노선 영향 계산 (FR-11, DB.md incident_routes).
 * 각 활성 이례상황마다
 *   1) 범위 사각형(반경 포함) 안에 정류장이 있는 노선만 후보로 뽑고 (DB 1차 필터 — 노선 3,755개 전부 돌지 않도록)
 *   2) 노선 형상(route_paths, 없으면 정류장 직선)과 정류장 좌표에 대해
 *        POINT   : 형상 구간이 반경 안 / 정류장이 반경 안
 *        LINE    : 형상 구간과 이례상황 구간 사이 거리가 반경 이하
 *        POLYGON : 정류장 또는 형상 점이 다각형 안 (ray casting)
 *      을 판정해, 걸린 정류장 순번의 최소~최대를 from_seq/to_seq 로 저장한다.
 *      형상 점이 걸렸을 때는 그 점에서 가장 가까운 정류장의 순번을 쓴다.
 * 순수 계산 부분(affectedSpan)은 DB 없이 호출할 수 있어 단위 검증이 가능하다.
 */
@Service
public class IncidentImpactService {

    private static final Logger log = LoggerFactory.getLogger(IncidentImpactService.class);

    private final IncidentMapper incidentMapper;
    private final RouteMapper routeMapper;

    public IncidentImpactService(IncidentMapper incidentMapper, RouteMapper routeMapper) {
        this.incidentMapper = incidentMapper;
        this.routeMapper = routeMapper;
    }

    /** 오늘 진행 중/예정인 모든 이례상황의 영향 노선을 다시 계산한다. 반환값 = 영향 행 수 */
    @Transactional
    public int recompute() {
        OffsetDateTime now = OffsetDateTime.now();
        OffsetDateTime dayEnd = TimeUtil.now().toLocalDate().plusDays(1).atStartOfDay(TimeUtil.SEOUL).toOffsetDateTime();
        int total = 0;
        for (Incident inc : incidentMapper.findActive(now, dayEnd)) {
            try {
                total += recomputeOne(inc);
            } catch (Exception e) {
                log.warn("[이례상황] 영향 계산 실패 id={} '{}': {}", inc.getId(), inc.getTitle(), e.toString());
            }
        }
        log.info("[이례상황] 영향 노선 재계산 완료 — 영향 행 {}건", total);
        return total;
    }

    @Transactional
    public int recomputeOne(Incident inc) {
        Geometry g = inc.getGeometry();
        if (g.getPoints().isEmpty()) return 0;
        double[] box = g.bbox();
        List<String> candidates = routeMapper.findRouteIdsInBox(box[0], box[1], box[2], box[3]);
        List<IncidentRouteRow> rows = new ArrayList<>();
        for (String routeId : candidates) {
            List<RouteStop> stops = routeMapper.findStops(routeId);
            if (stops.isEmpty()) continue;
            List<PathPoint> path = routeMapper.findPath(routeId);
            int[] span = affectedSpan(g, stops, path);
            if (span != null) rows.add(new IncidentRouteRow(inc.getId(), routeId, span[0], span[1]));
        }
        incidentMapper.deleteRoutesOf(inc.getId());
        for (IncidentRouteRow r : rows) incidentMapper.insertRoute(r);
        log.debug("[이례상황] id={} '{}' 후보 {}건 → 영향 {}건", inc.getId(), inc.getTitle(), candidates.size(), rows.size());
        return rows.size();
    }

    /**
     * 순수 계산: 이례상황 범위가 노선에 걸리면 [fromSeq, toSeq], 아니면 null.
     * @param stops 노선 정류장 (순번 오름차순, 좌표 포함)
     * @param path  노선 형상 (비어 있으면 정류장 좌표를 직선으로 연결한 것을 쓴다)
     */
    public static int[] affectedSpan(Geometry g, List<RouteStop> stops, List<PathPoint> path) {
        if (g == null || g.getType() == null || g.getPoints().isEmpty() || stops == null || stops.isEmpty()) return null;
        List<PathPoint> shape = path == null || path.isEmpty()
                ? stops.stream().map(s -> new PathPoint(s.getLat(), s.getLng())).toList() : path;
        boolean fallback = path == null || path.isEmpty();
        double radius = g.getRadiusM() == null ? 0 : g.getRadiusM();
        List<PathPoint> pts = g.getPoints();
        TreeSet<Integer> seqs = new TreeSet<>();

        // 1) 정류장 자체가 범위 안인지
        for (RouteStop s : stops) {
            if (inRange(g, pts, radius, s.getLat(), s.getLng())) seqs.add(s.getSeq());
        }
        // 2) 형상 구간이 범위에 걸리는지 (정류장 사이 도로가 통제 구간을 지나는 경우)
        for (int i = 0; i + 1 < shape.size(); i++) {
            PathPoint a = shape.get(i), b = shape.get(i + 1);
            boolean hit;
            switch (g.getType()) {
                case "POINT" -> hit = GeoUtil.pointToSegmentM(pts.get(0).getLat(), pts.get(0).getLng(),
                        a.getLat(), a.getLng(), b.getLat(), b.getLng()) <= radius;
                case "LINE" -> {
                    hit = false;
                    for (int j = 0; j + 1 < pts.size() && !hit; j++) {
                        hit = GeoUtil.segmentToSegmentM(a.getLat(), a.getLng(), b.getLat(), b.getLng(),
                                pts.get(j).getLat(), pts.get(j).getLng(), pts.get(j + 1).getLat(), pts.get(j + 1).getLng()) <= radius;
                    }
                }
                case "POLYGON" -> hit = GeoUtil.pointInPolygon(a.getLat(), a.getLng(), pts) || GeoUtil.pointInPolygon(b.getLat(), b.getLng(), pts);
                default -> hit = false;
            }
            if (!hit) continue;
            if (fallback) {
                // 정류장 직선이면 구간 i 는 정류장 i 와 i+1 사이
                seqs.add(stops.get(i).getSeq());
                seqs.add(stops.get(i + 1).getSeq());
            } else {
                seqs.add(nearestStopSeq(stops, a));
                seqs.add(nearestStopSeq(stops, b));
            }
        }
        if (seqs.isEmpty()) return null;
        return new int[] { seqs.first(), seqs.last() };
    }

    /** 점이 이례상황 범위 안인지 (POINT: 반경, LINE: 선까지 거리, POLYGON: 내부) */
    private static boolean inRange(Geometry g, List<PathPoint> pts, double radius, double lat, double lng) {
        switch (g.getType()) {
            case "POINT": return GeoUtil.distanceM(lat, lng, pts.get(0).getLat(), pts.get(0).getLng()) <= radius;
            case "LINE":
                for (int j = 0; j + 1 < pts.size(); j++) {
                    if (GeoUtil.pointToSegmentM(lat, lng, pts.get(j).getLat(), pts.get(j).getLng(),
                            pts.get(j + 1).getLat(), pts.get(j + 1).getLng()) <= radius) return true;
                }
                return pts.size() == 1 && GeoUtil.distanceM(lat, lng, pts.get(0).getLat(), pts.get(0).getLng()) <= radius;
            case "POLYGON": return GeoUtil.pointInPolygon(lat, lng, pts);
            default: return false;
        }
    }

    private static int nearestStopSeq(List<RouteStop> stops, PathPoint p) {
        RouteStop best = stops.get(0);
        double bestD = Double.MAX_VALUE;
        for (RouteStop s : stops) {
            double d = GeoUtil.distanceM(p.getLat(), p.getLng(), s.getLat(), s.getLng());
            if (d < bestD) { bestD = d; best = s; }
        }
        return best.getSeq();
    }
}
