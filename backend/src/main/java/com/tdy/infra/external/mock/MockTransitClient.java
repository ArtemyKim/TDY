package com.tdy.infra.external.mock;

import java.util.ArrayList;
import java.util.List;

import com.tdy.domain.route.dto.PathPoint;
import com.tdy.domain.route.dto.Route;
import com.tdy.domain.route.dto.RouteStop;
import com.tdy.domain.route.mapper.RouteMapper;
import com.tdy.domain.stop.dto.Stop;
import com.tdy.domain.stop.mapper.StopMapper;
import com.tdy.domain.transit.dto.Itinerary;
import com.tdy.domain.transit.dto.Leg;
import com.tdy.domain.transit.dto.LegPoint;
import com.tdy.domain.transit.dto.LegRoute;
import com.tdy.global.common.GeoUtil;
import com.tdy.infra.external.TransitClient;

/**
 * MOCK 대중교통 경로탐색 (카카오·TMAP 키가 없을 때). 프로토타입 경로 카드 3장을 흉내 낸다.
 *  1) "최소 환승": 도보 → 버스 A(출발 인근 정류장 → 도착 인근 정류장) → 도보, 예측 2석
 *  2) "좌석 여유": 도보 → 버스 B → 도보, 예측 18석 (조금 더 오래 걸림)
 *  3) "지하철 환승": 도보 → 버스 A(중간 정류장까지) → 도보 → 2호선 → 도보, 환승 1회
 * 출발/도착 인근의 실제 정류장 좌표를 쓰고, 두 정류장을 모두 지나는 실제 노선이 있으면 그 노선 ID/번호를 쓴다.
 * 없으면 시연 노선 1004(232000073)·G6005(232000118)로 대체한다.
 */
public class MockTransitClient implements TransitClient {

    private static final String DEMO_ROUTE_A = "232000073"; // 1004
    private static final String DEMO_ROUTE_B = "232000118"; // G6005

    private final StopMapper stopMapper;
    private final RouteMapper routeMapper;

    public MockTransitClient(StopMapper stopMapper, RouteMapper routeMapper) {
        this.stopMapper = stopMapper;
        this.routeMapper = routeMapper;
    }

    @Override
    public List<Itinerary> searchRoutes(double startLat, double startLng, String startName,
                                        double endLat, double endLng, String endName, String departAt) {
        String sName = startName == null || startName.isBlank() ? "출발지" : startName;
        String eName = endName == null || endName.isBlank() ? "도착지" : endName;
        Stop from = nearestStop(startLat, startLng);
        Stop to = nearestStop(endLat, endLng);
        double fLat = from != null ? from.getLat() : startLat + 0.001, fLng = from != null ? from.getLng() : startLng + 0.001;
        double tLat = to != null ? to.getLat() : endLat - 0.001, tLng = to != null ? to.getLng() : endLng - 0.001;
        String fName = from != null ? from.getName() : "인근 정류장";
        String tName = to != null ? to.getName() : "도착지 정류장";

        // 두 정류장을 모두 지나는 실제 노선 (없으면 시연 노선)
        List<Route> cands = from != null && to != null ? routeMapper.findThroughBoth(from.getStopId(), to.getStopId(), true) : List.of();
        Route a = !cands.isEmpty() ? cands.get(0) : routeMapper.findById(DEMO_ROUTE_A);
        Route b = cands.size() > 1 ? cands.get(1) : routeMapper.findById(DEMO_ROUTE_B);
        if (a == null) a = placeholder(DEMO_ROUTE_A, "1004");
        if (b == null) b = placeholder(DEMO_ROUTE_B, "G6005");

        int walkIn = walkMin(startLat, startLng, fLat, fLng);
        int walkOut = walkMin(tLat, tLng, endLat, endLng);
        double distKm = GeoUtil.distanceM(fLat, fLng, tLat, tLng) / 1000.0;
        int busMin = (int) Math.max(10, Math.round(distKm * 2.2));
        int stops = (int) Math.max(2, Math.round(distKm / 1.5));

        List<PathPoint> busPath = busPath(a, from, to, fLat, fLng, tLat, tLng);
        LegPoint sP = new LegPoint(sName, null, startLat, startLng), eP = new LegPoint(eName, null, endLat, endLng);
        LegPoint fP = new LegPoint(fName, from != null ? from.getStopId() : null, fLat, fLng);
        LegPoint tP = new LegPoint(tName, to != null ? to.getStopId() : null, tLat, tLng);
        List<Leg> legs1 = List.of(
                Leg.walk(walkIn, null, sP, fP, List.of(pt(startLat, startLng), pt(fLat, fLng))),
                Leg.bus(busMin, null, fP, tP, stops, busPath, List.of(legRoute(a, from, to, 2))),
                Leg.walk(walkOut, null, tP, eP, List.of(pt(tLat, tLng), pt(endLat, endLng))));
        Itinerary it1 = new Itinerary("mock-1", walkIn + busMin + walkOut, 0, null, 0, 2800, null, "BUS", "최소 환승", legs1);

        List<Leg> legs2 = List.of(
                Leg.walk(walkIn, null, sP, fP, List.of(pt(startLat, startLng), pt(fLat, fLng))),
                Leg.bus(busMin + 5, null, fP, tP, stops + 1, busPath(b, from, to, fLat, fLng, tLat, tLng), List.of(legRoute(b, from, to, 18))),
                Leg.walk(walkOut, null, tP, eP, List.of(pt(tLat, tLng), pt(endLat, endLng))));
        Itinerary it2 = new Itinerary("mock-2", walkIn + busMin + 5 + walkOut, 0, null, 0, 2800, null, "BUS", "좌석 여유", legs2);

        // 지하철 환승: 버스로 중간까지 → 2호선
        PathPoint mid = busPath.get(busPath.size() / 2);
        int busHalf = Math.max(5, busMin / 2);
        int subMin = Math.max(6, (int) Math.round(GeoUtil.distanceM(mid.getLat(), mid.getLng(), tLat, tLng) / 1000.0 * 1.8));
        LegPoint midStop = new LegPoint("환승 정류장", null, mid.getLat(), mid.getLng());
        LegPoint midSta = new LegPoint("환승역", null, mid.getLat() + 0.0005, mid.getLng() + 0.0005);
        LegPoint endSta = new LegPoint("도착역", null, tLat, tLng - 0.001);
        List<Leg> legs3 = List.of(
                Leg.walk(walkIn, null, sP, fP, List.of(pt(startLat, startLng), pt(fLat, fLng))),
                Leg.bus(busHalf, null, fP, midStop, Math.max(1, stops / 2), busPath.subList(0, busPath.size() / 2 + 1), List.of(legRoute(a, from, null, 2))),
                Leg.walk(4, null, midStop, midSta, List.of(mid, pt(midSta.lat(), midSta.lng()))),
                Leg.subway(subMin, null, midSta, endSta, Math.max(2, subMin / 2), List.of(pt(midSta.lat(), midSta.lng()), pt(endSta.lat(), endSta.lng())), "2호선", "#00A84D"),
                Leg.walk(walkOut + 5, null, endSta, eP, List.of(pt(endSta.lat(), endSta.lng()), pt(endLat, endLng))));
        Itinerary it3 = new Itinerary("mock-3", walkIn + busHalf + 4 + subMin + walkOut + 5, 0, null, 1, 1550 + 1250, null, "BUS", "지하철 환승", legs3);

        return List.of(it1, it2, it3);
    }

    private Stop nearestStop(double lat, double lng) {
        double dLat = GeoUtil.latDelta(1000), dLng = GeoUtil.lngDelta(lat, 1000);
        Stop best = null;
        double bestD = Double.MAX_VALUE;
        try {
            for (Stop s : stopMapper.findInBox(lat - dLat, lat + dLat, lng - dLng, lng + dLng)) {
                double d = GeoUtil.distanceM(lat, lng, s.getLat(), s.getLng());
                if (d < bestD) { bestD = d; best = s; }
            }
        } catch (Exception ignore) { /* DB 없이도 동작 (좌표만으로 경로 생성) */ }
        return best;
    }

    /** 노선이 두 정류장을 모두 지나면 그 사이 정류장 좌표를, 아니면 출발→중간→도착 직선 */
    private List<PathPoint> busPath(Route r, Stop from, Stop to, double fLat, double fLng, double tLat, double tLng) {
        List<PathPoint> pts = new ArrayList<>();
        try {
            if (r != null && from != null && to != null) {
                RouteStop a = routeMapper.findStop(r.getRouteId(), from.getStopId());
                RouteStop b = routeMapper.findStop(r.getRouteId(), to.getStopId());
                if (a != null && b != null && a.getSeq() < b.getSeq()) {
                    for (RouteStop s : routeMapper.findStops(r.getRouteId())) {
                        if (s.getSeq() >= a.getSeq() && s.getSeq() <= b.getSeq()) pts.add(pt(s.getLat(), s.getLng()));
                    }
                }
            }
        } catch (Exception ignore) { /* 아래 직선으로 대체 */ }
        if (pts.size() < 2) {
            pts.clear();
            pts.add(pt(fLat, fLng));
            pts.add(pt((fLat + tLat) / 2, (fLng + tLng) / 2));
            pts.add(pt(tLat, tLng));
        }
        return pts;
    }

    /** 시연용 LegRoute: 노선이 두 정류장을 지나면 순번까지 채운다 */
    private LegRoute legRoute(Route r, Stop from, Stop to, int seat) {
        Integer fromSeq = null, toSeq = null;
        try {
            if (from != null) { RouteStop a = routeMapper.findStop(r.getRouteId(), from.getStopId()); fromSeq = a == null ? null : a.getSeq(); }
            if (to != null) { RouteStop b = routeMapper.findStop(r.getRouteId(), to.getStopId()); toSeq = b == null ? null : b.getSeq(); }
        } catch (Exception ignore) { /* DB 없이도 동작 */ }
        return new LegRoute(r.getRouteId(), r.getNumber(), r.getType(), r.getTypeGroup(), LegRoute.colorOf(r.getType()),
                from != null ? from.getStopId() : null, to != null ? to.getStopId() : null, fromSeq, toSeq, null, seat);
    }

    private static int walkMin(double lat1, double lng1, double lat2, double lng2) {
        // 도보 약 70m/분, 최소 2분
        return (int) Math.max(2, Math.round(GeoUtil.distanceM(lat1, lng1, lat2, lng2) / 70.0));
    }

    private static Route placeholder(String id, String number) {
        Route r = new Route();
        r.setRouteId(id);
        r.setNumber(number);
        r.setRegion("GG");
        r.setType("광역직행");
        return r;
    }

    private static PathPoint pt(double lat, double lng) {
        return new PathPoint(Math.round(lat * 1e6) / 1e6, Math.round(lng * 1e6) / 1e6);
    }

    @Override
    public String sourceName() {
        return "MOCK";
    }
}
