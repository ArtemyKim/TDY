package com.tdy.domain.transit.service;

import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;

import com.tdy.domain.bus.dto.Arrival;
import com.tdy.domain.bus.service.BusService;
import com.tdy.domain.incident.model.IncidentImpact;
import com.tdy.domain.incident.service.IncidentService;
import com.tdy.domain.transit.dto.Itinerary;
import com.tdy.domain.transit.dto.Leg;
import com.tdy.domain.transit.dto.LegRoute;
import com.tdy.domain.transit.dto.TransitRequest;
import com.tdy.domain.transit.dto.TransitResponse;
import com.tdy.global.common.TimeUtil;
import com.tdy.global.config.TdyProperties;
import com.tdy.infra.external.TransitClient;

/**
 * 대중교통 경로탐색 서비스 (FR-02, FR-06 탑승 실패 시 대안, API.md §7).
 * - 카카오(또는 TMAP) 실패 시 MOCK 결과로 폴백해 화면이 멈추지 않게 한다 (NFR-02)
 * - BUS 구간의 노선 묶음에 실시간 도착·예측 좌석을 붙이고 가장 빨리 오는 노선을 대표로 (enrichRoutes), 버스 시작 경로를 앞에 (busFirst),
 *   경로마다 tag(최소 환승/좌석 여유/지하철 환승)를 붙인다
 * - 경로의 BUS 노선에 걸린 이례상황(IncidentImpact)을 incidents 로 함께 돌려준다 ("내 경로에 이례상황 있음" 배너)
 * - 이례상황 때문에 더 걸리는 시간을 경로별로 계산해 delays 로 돌려준다 (DelayCalculator)
 * - 이례상황을 피하는 경로를 앞에 두고 "우회 추천" 태그를 붙인다. 후보가 전부 걸리면 근처 지하철역 경유 우회 경로를 추가한다 (DetourPlanner)
 */
@Service
public class TransitService {

    private static final Logger log = LoggerFactory.getLogger(TransitService.class);

    private final TransitClient client;
    private final TransitClient fallback;
    private final IncidentService incidentService;
    private final BusService busService;
    private final DetourPlanner detourPlanner;
    private final TdyProperties props;

    public TransitService(@Qualifier("transitClient") TransitClient transitClient,
                          @Qualifier("mockTransitClient") TransitClient mockTransitClient, IncidentService incidentService,
                          BusService busService, DetourPlanner detourPlanner, TdyProperties props) {
        this.props = props;
        this.client = transitClient;
        this.fallback = mockTransitClient;
        this.incidentService = incidentService;
        this.busService = busService;
        this.detourPlanner = detourPlanner;
    }

    public TransitResponse search(TransitRequest req) {
        return search(req.start().lat(), req.start().lng(), req.start().name(),
                req.end().lat(), req.end().lng(), req.end().name(), req.departAt());
    }

    public TransitResponse search(double startLat, double startLng, String startName,
                                  double endLat, double endLng, String endName, String departAt) {
        List<Itinerary> list;
        String source;
        TransitClient used = client; // 우회 재탐색도 같은 클라이언트로
        try {
            list = client.searchRoutes(startLat, startLng, startName, endLat, endLng, endName, departAt);
            source = client.sourceName();
        } catch (Exception e) {
            log.warn("경로탐색 실패, MOCK 으로 대체: {}", e.toString());
            list = fallback.searchRoutes(startLat, startLng, startName, endLat, endLng, endName, departAt);
            source = fallback.sourceName();
            used = fallback;
        }
        ZonedDateTime depart = parseDepart(departAt);
        List<Itinerary> out = new ArrayList<>();
        Set<String> routeIds = new LinkedHashSet<>();
        for (Itinerary it : list) {
            Itinerary enriched = enrichRoutes(it);
            if (enriched.arriveAt() == null) enriched = enriched.withArriveAt(TimeUtil.iso(depart.plusMinutes(enriched.totalMin())));
            out.add(enriched);
            for (Leg l : enriched.legs()) for (LegRoute r : l.routes()) if (r.routeId() != null) routeIds.add(r.routeId());
        }
        out = busFirst(out);
        out = assignTags(out);

        /* 이례상황 회피: 걸리지 않는 경로를 앞으로("우회 추천"). 전부 걸렸으면 근처 지하철역 경유 우회 경로를 찾아 앞에 붙인다 */
        final List<IncidentImpact> baseImpacts = incidentService.impactsForRoutes(new ArrayList<>(routeIds));
        List<IncidentImpact> impacts = baseImpacts;
        out = DetourPlanner.prioritize(out, baseImpacts);
        if (!out.isEmpty() && !"MOCK".equals(source) && out.stream().allMatch(it -> DetourPlanner.hits(it, baseImpacts))) {
            List<Itinerary> detours = detourPlanner.viaNearestStation(used, startLat, startLng, startName, endLat, endLng, endName, departAt,
                    incidentService::impactsForRoutes);
            if (!detours.isEmpty()) {
                List<Itinerary> merged = new ArrayList<>();
                for (Itinerary d : detours) {
                    Itinerary enriched = enrichRoutes(d).withArriveAt(TimeUtil.iso(depart.plusMinutes(d.totalMin())));
                    merged.add(enriched);
                    for (Leg l : enriched.legs()) for (LegRoute r : l.routes()) if (r.routeId() != null) routeIds.add(r.routeId());
                }
                merged.addAll(out);
                out = merged;
                impacts = incidentService.impactsForRoutes(new ArrayList<>(routeIds));
            }
        }
        // 이례상황 때문에 더 걸리는 시간 (경로 카드의 "20분 + 10분")
        Map<String, Integer> delays = new LinkedHashMap<>();
        for (Itinerary it : out) {
            int d = DelayCalculator.delayMin(it, impacts, depart, props.getIncident()::slowPct);
            if (d > 0 && it.id() != null) delays.put(it.id(), d);
        }
        return new TransitResponse(out, onMySegments(impacts, out), source, delays);
    }

    /**
     * 노선 전체가 아니라 "내가 타는 구간(승차~하차 정류장 순번)"과 겹치는 이례상황만 남긴다.
     * 예전엔 노선 ID 만 보고 붙여서, 40개 정류장짜리 노선의 반대쪽 끝에 있는 집회도 "내 경로에 통제 있음"으로 떴다.
     * 루틴 푸시(RoutineService.incidentsOf)와 같은 기준. 매칭이 안 돼 순번을 모르는 구간은 보수적으로 포함한다.
     */
    static List<IncidentImpact> onMySegments(List<IncidentImpact> all, List<Itinerary> itineraries) {
        List<IncidentImpact> out = new ArrayList<>();
        for (IncidentImpact i : all) {
            boolean hit = false;
            for (Itinerary it : itineraries) {
                for (Leg l : it.legs()) {
                    for (LegRoute lr : l.routes()) {
                        if (lr.routeId() == null || !lr.routeId().equals(i.getRouteId())) continue;
                        if (lr.fromSeq() == null || lr.toSeq() == null || i.overlaps(lr.fromSeq(), lr.toSeq())) hit = true;
                    }
                }
            }
            if (hit) out.add(i);
        }
        return out;
    }

    /** 첫 구간이 버스인 경로를 앞에, 지하철로 시작하는 경로를 뒤에 (각 그룹 안의 순서는 유지). 좌석 예측이 핵심이라 버스 시작을 우선한다 */
    static List<Itinerary> busFirst(List<Itinerary> list) {
        List<Itinerary> bus = new ArrayList<>(), rest = new ArrayList<>();
        for (Itinerary it : list) (("BUS".equals(it.firstMode())) ? bus : rest).add(it);
        bus.addAll(rest);
        return bus;
    }

    private static ZonedDateTime parseDepart(String departAt) {
        if (departAt == null || departAt.isBlank()) return TimeUtil.now();
        try {
            return ZonedDateTime.parse(departAt).withZoneSameInstant(TimeUtil.SEOUL);
        } catch (Exception e) {
            ZonedDateTime t = TimeUtil.todayAt(departAt);
            return t != null ? t : TimeUtil.now();
        }
    }

    /**
     * BUS 구간의 노선 묶음마다 승차 정류장(매칭된 stopId) 기준 실시간 도착정보를 붙이고,
     * 가장 빨리 오는 매칭 노선을 대표(representativeIdx)로 삼는다. 실시간이 하나도 없으면 첫 매칭 노선(없으면 0). best-effort.
     */
    Itinerary enrichRoutes(Itinerary it) {
        List<Leg> legs = new ArrayList<>();
        for (Leg l : it.legs()) {
            if (!l.isBus() || l.routes().isEmpty()) { legs.add(l); continue; }
            List<LegRoute> routes = new ArrayList<>();
            int rep = -1;
            Integer repSec = null;
            for (int i = 0; i < l.routes().size(); i++) {
                LegRoute r = l.routes().get(i);
                if (r.isMatched() && r.fromStopId() != null) {
                    try {
                        List<Arrival> arr = busService.arrivalsFor(r.routeId(), r.fromStopId());
                        Arrival first = arr.isEmpty() ? null : arr.get(0);
                        if (first != null && first.arrivalSec() != null) {
                            r = r.withArrival(first);
                            if (repSec == null || first.arrivalSec() < repSec) { repSec = first.arrivalSec(); rep = i; }
                        }
                    } catch (Exception e) {
                        log.debug("경로 실시간 보강 실패 route={} stop={}: {}", r.routeId(), r.fromStopId(), e.toString());
                    }
                    if (rep < 0 && repSec == null) rep = i; // 실시간 없을 때의 임시 대표 = 첫 매칭 노선
                }
                routes.add(r);
            }
            legs.add(l.withRoutes(routes, Math.max(rep, 0)));
        }
        return it.withLegs(legs);
    }

    /**
     * 태그 부여 (프로토타입 경로 카드): 환승 최소 → "최소 환승", BUS 예측 좌석이 가장 여유로운 경로 → "좌석 여유",
     * 지하철 구간이 있는 경로 → "지하철 환승". 한 경로에는 태그 하나만, 태그마다 한 경로만.
     */
    static List<Itinerary> assignTags(List<Itinerary> list) {
        if (list.isEmpty()) return list;
        String[] tags = new String[list.size()];
        // 이미 클라이언트(MOCK)가 태그를 준 경우 유지
        for (int i = 0; i < list.size(); i++) tags[i] = list.get(i).tag();
        if (java.util.Arrays.stream(tags).allMatch(t -> t == null)) {
            int minTr = -1;
            for (int i = 0; i < list.size(); i++) if (minTr < 0 || list.get(i).transfers() < list.get(minTr).transfers()) minTr = i;
            tags[minTr] = "최소 환승";
            int best = -1;
            for (int i = 0; i < list.size(); i++) {
                Integer s = list.get(i).minBusPredictedSeat();
                if (s == null || tags[i] != null) continue;
                if (best < 0 || s > list.get(best).minBusPredictedSeat()) best = i;
            }
            if (best >= 0) tags[best] = "좌석 여유";
            for (int i = 0; i < list.size(); i++) {
                if (tags[i] == null && list.get(i).hasSubway()) { tags[i] = "지하철 환승"; break; }
            }
        }
        List<Itinerary> out = new ArrayList<>();
        for (int i = 0; i < list.size(); i++) out.add(list.get(i).withTag(tags[i]));
        return out;
    }

    /** 가장 빠른 경로 1개 (루틴 실패 시 대안용). 없으면 null */
    public Itinerary best(double startLat, double startLng, String startName, double endLat, double endLng, String endName) {
        List<Itinerary> list = search(startLat, startLng, startName, endLat, endLng, endName, null).itineraries();
        return list.isEmpty() ? null : list.get(0);
    }
}
