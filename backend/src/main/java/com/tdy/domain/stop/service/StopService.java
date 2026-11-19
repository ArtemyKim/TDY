package com.tdy.domain.stop.service;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Service;

import com.tdy.domain.route.mapper.RouteMapper;
import com.tdy.domain.stop.dto.Station;
import com.tdy.domain.stop.dto.Stop;
import com.tdy.domain.stop.dto.StopDetail;
import com.tdy.domain.stop.dto.StopDirection;
import com.tdy.domain.stop.dto.StopRouteNumber;
import com.tdy.domain.stop.mapper.StationMapper;
import com.tdy.domain.stop.mapper.StopMapper;
import com.tdy.global.common.GeoUtil;
import com.tdy.global.exception.BusinessException;
import com.tdy.global.exception.ErrorCode;

/**
 * 정류장/지하철역 조회 서비스 (FR-01 주변 정류장, FR-02 검색, FR-03, API.md §3·§6).
 * - Stop.routeNumbers(최대 6개) 를 한 번의 쿼리로 채운다
 * - 정류장 상세: 같은 이름의 지하철역이 150m 안에 있으면 subway 로 붙인다
 */
@Service
public class StopService {

    /** 정류장 ↔ 지하철역 연결 판정 거리 */
    public static final int SUBWAY_LINK_M = 150;
    /** Stop.routeNumbers 미리보기 개수 */
    public static final int ROUTE_NUMBER_PREVIEW = 6;

    private final StopDiscoveryService discovery;
    private final StopMapper stopMapper;
    private final StationMapper stationMapper;
    private final RouteMapper routeMapper;

    public StopService(StopMapper stopMapper, StationMapper stationMapper, RouteMapper routeMapper, StopDiscoveryService discovery) {
        this.discovery = discovery;
        this.stopMapper = stopMapper;
        this.stationMapper = stationMapper;
        this.routeMapper = routeMapper;
    }

    public Stop getStop(String stopId) {
        Stop s = stopMapper.findById(stopId);
        if (s == null) throw new BusinessException(ErrorCode.STOP_NOT_FOUND);
        return s;
    }

    /** Stop + routes + subway(150m 안 같은 이름 역) */
    public StopDetail getDetail(String stopId) {
        return getDetail(stopId, false);
    }

    /**
     * @param withDirection 방면(다음 정류장 이름)을 함께 채운다 — 쿼리가 하나 더 들어가므로
     *                      필요한 화면(익명 메신저: 100m 밖에서 열어 본 정류장이 어느 방향인지 알려 줄 때)에서만 true
     */
    public StopDetail getDetail(String stopId, boolean withDirection) {
        Stop s = getStop(stopId);
        fillRouteNumbers(List.of(s));
        if (withDirection) fillDirections(List.of(s));
        return StopDetail.of(s, routeMapper.findByStopId(stopId), linkedStation(s));
    }

    /**
     * 정류장과 "같은 이름"인 역: 정류장 이름에서 '역' 앞부분(또는 앞 2글자)이 역 이름에 포함되거나 그 반대.
     * 예) "광화문역7번출구" ↔ "광화문", "풍무역" ↔ "풍무"
     */
    public Station linkedStation(Stop s) {
        List<Station> near = nearbyStations(s.getLat(), s.getLng(), SUBWAY_LINK_M);
        String stopName = s.getName() == null ? "" : s.getName();
        String key = stopName.contains("역") ? stopName.substring(0, stopName.indexOf('역')) : stopName;
        if (key.length() < 2) key = stopName.length() >= 2 ? stopName.substring(0, 2) : stopName;
        for (Station st : near) {
            String n = st.getName() == null ? "" : st.getName();
            if (!key.isEmpty() && (n.contains(key) || stopName.contains(n))) return st;
        }
        return null;
    }

    public List<Stop> searchByName(String q, int limit) {
        discovery.discoverByName(q);
        List<Stop> list = stopMapper.findByName(q.trim(), limit);
        fillRouteNumbers(list);
        return list;
    }

    /** 좌표 반경(m) 내 정류장. DB 사각형 필터 후 하버사인으로 정확히 거르고 거리순 정렬 */
    public List<Stop> nearby(double lat, double lng, int radiusM) {
        discovery.discoverAround(lat, lng, radiusM);
        double dLat = GeoUtil.latDelta(radiusM);
        double dLng = GeoUtil.lngDelta(lat, radiusM);
        List<Stop> box = stopMapper.findInBox(lat - dLat, lat + dLat, lng - dLng, lng + dLng);
        List<Stop> result = new ArrayList<>();
        for (Stop s : box) {
            double d = GeoUtil.distanceM(lat, lng, s.getLat(), s.getLng());
            if (d <= radiusM) {
                s.setDistanceM((int) Math.round(d));
                result.add(s);
            }
        }
        result.sort(Comparator.comparing(Stop::getDistanceM));
        // 줌아웃으로 반경이 커지면 너무 많아지므로 가까운 400개까지만 (지도 마커 성능)
        if (result.size() > 400) result = new ArrayList<>(result.subList(0, 400));
        fillRouteNumbers(result);
        return result;
    }

    /** 가장 가까운 정류장 (반경 안에 없으면 null) — 역지오코딩 안내, 지도 첫 진입 */
    public Stop nearest(double lat, double lng, int radiusM) {
        List<Stop> list = nearby(lat, lng, radiusM);
        return list.isEmpty() ? null : list.get(0);
    }

    /** 정류장 목록에 routeNumbers(최대 6개) 채우기 — 한 번의 IN 쿼리 */
    public void fillRouteNumbers(List<Stop> stops) {
        if (stops == null || stops.isEmpty()) return;
        List<String> ids = stops.stream().map(Stop::getStopId).toList();
        Map<String, List<String>> byStop = new HashMap<>();
        for (StopRouteNumber r : stopMapper.findRouteNumbersByStops(ids)) {
            List<String> l = byStop.computeIfAbsent(r.getStopId(), k -> new ArrayList<>());
            if (l.size() < ROUTE_NUMBER_PREVIEW && !l.contains(r.getNumber())) l.add(r.getNumber());
        }
        for (Stop s : stops) s.setRouteNumbers(byStop.getOrDefault(s.getStopId(), List.of()));
    }

    /**
     * 정류장 목록에 direction(방면) 채우기 — 한 번의 IN 쿼리.
     * 같은 이름 정류장이 여러 개인 곳(구로구청 등)에서 어느 쪽인지 사람이 알아보게 하는 용도라,
     * 필요한 화면(익명 메신저의 주변 정류장 칩, 통합 검색의 정류장 결과)에서만 쓴다. 지도 마커처럼 수백 개를 그리는 곳에서는 호출하지 않는다.
     */
    public void fillDirections(List<Stop> stops) {
        if (stops == null || stops.isEmpty()) return;
        List<String> ids = stops.stream().map(Stop::getStopId).toList();
        Map<String, String> byStop = new HashMap<>();
        for (StopDirection d : stopMapper.findDirectionsByStops(ids)) byStop.put(d.getStopId(), d.getDirection());
        for (Stop s : stops) s.setDirection(byStop.get(s.getStopId()));
    }

    // ---------- 지하철역 ----------

    public Station getStation(String stationId) {
        Station s = stationMapper.findById(stationId);
        if (s == null) throw new BusinessException(ErrorCode.STATION_NOT_FOUND);
        return s;
    }

    public List<Station> searchStations(String q, int limit) {
        return stationMapper.findByName(q.trim(), limit);
    }

    public List<Station> nearbyStations(double lat, double lng, int radiusM) {
        double dLat = GeoUtil.latDelta(radiusM);
        double dLng = GeoUtil.lngDelta(lat, radiusM);
        List<Station> box = stationMapper.findInBox(lat - dLat, lat + dLat, lng - dLng, lng + dLng);
        List<Station> out = new ArrayList<>();
        for (Station s : box) {
            if (GeoUtil.distanceM(lat, lng, s.getLat(), s.getLng()) <= radiusM) out.add(s);
        }
        out.sort(Comparator.comparingDouble(s -> GeoUtil.distanceM(lat, lng, s.getLat(), s.getLng())));
        return out;
    }
}
