package com.tdy.domain.route.service;

import java.util.ArrayList;
import java.util.List;

import org.springframework.stereotype.Service;

import com.tdy.batch.RouteSyncJob;
import com.tdy.domain.bus.service.BusStateCache;
import com.tdy.domain.route.dto.PathPoint;
import com.tdy.domain.route.dto.Route;
import com.tdy.domain.route.dto.RouteDetail;
import com.tdy.domain.route.dto.RoutePathResponse;
import com.tdy.domain.route.dto.RouteStop;
import com.tdy.domain.route.mapper.RouteMapper;
import com.tdy.domain.transit.dto.LegRoute;
import com.tdy.global.common.GeoUtil;
import com.tdy.global.exception.BusinessException;
import com.tdy.global.exception.ErrorCode;

/**
 * 노선 조회 서비스 (FR-02 노선 검색, FR-03 정류장 목록, FR-06 루틴 후보 노선).
 * 번호 검색은 RouteDiscoveryService(LIVE 모드면 공공데이터에서 새 노선 등록)를 거치고,
 * 상세/정류장/형상 조회 전에는 RouteSyncJob.ensureSynced 로 정류장 목록이 채워져 있게 한다.
 */
@Service
public class RouteService {

    private final RouteMapper routeMapper;
    private final RouteDiscoveryService discovery;
    private final RouteSyncJob syncJob;
    private final BusStateCache busCache;

    public RouteService(RouteMapper routeMapper, RouteDiscoveryService discovery, RouteSyncJob syncJob, BusStateCache busCache) {
        this.routeMapper = routeMapper;
        this.discovery = discovery;
        this.syncJob = syncJob;
        this.busCache = busCache;
    }

    public Route getRoute(String routeId) {
        Route r = routeMapper.findById(routeId);
        if (r == null) throw new BusinessException(ErrorCode.ROUTE_NOT_FOUND);
        return r;
    }

    public List<Route> searchByNumber(String number) {
        return discovery.searchByNumber(number);
    }

    /** Route + stops(distM 포함) + runningBuses(캐시에 있는 현재 차량 수, 없으면 0) */
    public RouteDetail getDetail(String routeId) {
        Route r = getRoute(routeId);
        syncJob.ensureSynced(routeId);
        int running = busCache.get(routeId).map(s -> s.buses().size()).orElse(0);
        return RouteDetail.of(r, routeMapper.findStops(routeId), running);
    }

    public List<RouteStop> getStops(String routeId) {
        syncJob.ensureSynced(routeId);
        return routeMapper.findStops(routeId);
    }

    public RoutePathResponse getPath(String routeId) {
        return getPath(routeId, null, null);
    }

    /**
     * 노선 형상. fromStopId/toStopId 를 주면 **그 구간만** 잘라서 돌려준다 (루틴의 출발→도착 구간 표시용).
     * - 형상(route_paths)이 있으면: 출발/도착 정류장에 가장 가까운 형상 점을 찾아 그 사이를 자른다
     * - 없으면(경기도 전부): 정류장 좌표 직선 연결에서 순번 구간을 자른다
     * 출발 순번이 도착 순번보다 크면(반대 방향) 그대로 두 순번 사이를 돌려준다.
     */
    public RoutePathResponse getPath(String routeId, String fromStopId, String toStopId) {
        getRoute(routeId);
        syncJob.ensureSynced(routeId);
        List<RouteStop> stops = routeMapper.findStops(routeId);
        List<PathPoint> pts = routeMapper.findPath(routeId);
        boolean fromShape = !pts.isEmpty();
        if (!fromShape) {
            // 형상 데이터가 없으면 정류장 좌표를 직선으로 연결해 돌려준다
            pts = stops.stream().map(s -> new PathPoint(s.getLat(), s.getLng())).toList();
        }
        RouteStop from = fromStopId == null ? null : stops.stream().filter(s -> s.getStopId().equals(fromStopId)).findFirst().orElse(null);
        RouteStop to = toStopId == null ? null : stops.stream().filter(s -> s.getStopId().equals(toStopId)).findFirst().orElse(null);
        if (from != null && to != null && !pts.isEmpty()) {
            int i = fromShape ? nearestIndex(pts, from.getLat(), from.getLng()) : stops.indexOf(from);
            int j = fromShape ? nearestIndex(pts, to.getLat(), to.getLng()) : stops.indexOf(to);
            int a = Math.min(i, j), b = Math.max(i, j);
            pts = new java.util.ArrayList<>(pts.subList(a, Math.min(b + 1, pts.size())));
            // 형상에서 자르면 끝점이 정류장과 조금 어긋날 수 있어 정류장 좌표를 양끝에 붙인다
            if (fromShape) {
                RouteStop first = i <= j ? from : to, last = i <= j ? to : from;
                pts.add(0, new PathPoint(first.getLat(), first.getLng()));
                pts.add(new PathPoint(last.getLat(), last.getLng()));
            }
        }
        return new RoutePathResponse(routeId, pts, from, to);
    }

    /** 좌표에 가장 가까운 형상 점의 인덱스 */
    private static int nearestIndex(List<PathPoint> pts, double lat, double lng) {
        int best = 0;
        double bestD = Double.MAX_VALUE;
        for (int k = 0; k < pts.size(); k++) {
            double d = GeoUtil.distanceM(lat, lng, pts.get(k).getLat(), pts.get(k).getLng());
            if (d < bestD) { bestD = d; best = k; }
        }
        return best;
    }

    /**
     * 루틴 등록 "탈 수 있는 버스" 후보 (API.md §4 /routes/candidates).
     * 두 정류장을 모두 지나면서 출발 → 도착 순서인 노선을 우선하고, 그런 노선이 없으면 순서 무관하게 돌려준다.
     */
    public List<Route> candidates(String fromStopId, String toStopId) {
        List<Route> ordered = routeMapper.findThroughBoth(fromStopId, toStopId, true);
        if (!ordered.isEmpty()) return ordered;
        return routeMapper.findThroughBoth(fromStopId, toStopId, false);
    }

    /**
     * 경로의 버스 구간에 사용자가 노선을 추가할 때의 후보 (API.md §4): 승차 → 하차 정류장을 순서대로 지나는 노선을
     * LegRoute(순번 포함) 형태로 돌려준다. 승차=하차 정류장이면 빈 목록. 지선·마을·광역 가리지 않음.
     */
    public List<LegRoute> legCandidates(String fromStopId, String toStopId) {
        if (fromStopId == null || toStopId == null || fromStopId.equals(toStopId)) return List.of();
        List<LegRoute> out = new ArrayList<>();
        for (Route r : routeMapper.findThroughBoth(fromStopId, toStopId, true)) {
            RouteStop a = routeMapper.findStop(r.getRouteId(), fromStopId);
            RouteStop b = routeMapper.findStop(r.getRouteId(), toStopId);
            if (a == null || b == null) continue;
            out.add(LegRoute.unmatched(r.getNumber(), r.getType()).matched(r.getRouteId(), fromStopId, toStopId, a.getSeq(), b.getSeq()));
        }
        return out;
    }

    /** 노선이 두 정류장을 모두 지나는지 (루틴 등록 검증, ROUTINE_NO_ROUTE) */
    public boolean passesBoth(String routeId, String fromStopId, String toStopId) {
        return routeMapper.findStop(routeId, fromStopId) != null && routeMapper.findStop(routeId, toStopId) != null;
    }
}
