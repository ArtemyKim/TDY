package com.tdy.domain.routine.service;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.List;

import org.springframework.stereotype.Component;

import com.tdy.domain.bus.dto.Arrival;
import com.tdy.domain.bus.dto.RouteState;
import com.tdy.domain.bus.service.BusService;
import com.tdy.domain.route.dto.Route;
import com.tdy.domain.route.mapper.RouteMapper;
import com.tdy.domain.routine.dto.Routine;
import com.tdy.domain.routine.dto.RoutineItinerary;
import com.tdy.domain.transit.dto.Leg;
import com.tdy.domain.transit.dto.LegRoute;
import com.tdy.global.common.TimeUtil;

/**
 * 루틴의 "오늘 탈 경로·버스" 결정기 (FR-07, API.md §9 알람 규칙 A′).
 *
 * 선택 경로마다:
 *   첫 구간이 BUS   : 그 구간에서 사용자가 고른 노선들(없으면 매칭 전부) 각각에 대해 희망 탑승 시각(boardTime) 이전에 승차 정류장에
 *                     도착하는 마지막 버스를 추정한다 (시간표 추정 → 30분 전부터 실시간 보정). 가장 늦게 오는 것 = 그 경로의 대상 버스.
 *                     (출근길에 "먼저 오는 걸 탄다"는 것은 실시간 보정 단계에서 자연히 반영된다 — 희망 시각 이전 가장 늦은 차)
 *   첫 구간이 SUBWAY: SubwayTimetable 로 희망 시각 이전 마지막 열차 (임시: 배차 상수). 실시간 없음.
 *   경로 출발 시각(departBy) = 대상 도착 − (경로의 첫 도보 walkToFirstMin + 루틴의 walkAdjustMin)
 * 루틴 전체: 경로들의 departBy 중 가장 늦은 것이 기본 대상 경로(targetItineraryId). alarmAt = departBy − notifyMin.
 * 사용자가 /target 으로 바꾸면 오늘만 그 경로(및 노선).
 *
 * 순수 계산(scheduledArrival, pickLatestRoute/pickLatestItinerary, build)은 DB/실시간 없이 호출할 수 있어 단위 테스트가 가능하다.
 */
@Component
public class RoutineTargetResolver {

    /** 실시간 보정을 시작하는 시점 (희망 탑승 시각 몇 분 전) */
    public static final int REALTIME_WINDOW_MIN = 30;
    /** 희망 탑승 시각 이후 이만큼까지는 실시간 보정을 유지 (버스가 조금 늦는 경우) */
    public static final int REALTIME_GRACE_MIN = 10;
    /** 배차 간격을 모를 때의 기본값(분) */
    public static final int DEFAULT_HEADWAY_MIN = 15;

    /** 노선 하나의 추정 결과 (BUS 시작 경로의 첫 구간 노선마다 하나) */
    public record RouteEstimate(Route route, Integer fromSeq, ZonedDateTime scheduled, Arrival live,
                                ZonedDateTime arrival, boolean realtime) {
        public String routeId() { return route.getRouteId(); }
    }

    /** 경로 하나의 추정 결과 */
    public record ItineraryEstimate(RoutineItinerary itinerary, List<RouteEstimate> routes, RouteEstimate targetRoute,
                                    ZonedDateTime arrival, ZonedDateTime departBy, String basis) {
        public Long itineraryId() { return itinerary.getId(); }
        public String targetRouteId() { return targetRoute == null ? null : targetRoute.routeId(); }
    }

    /** 루틴 전체의 결정 결과 */
    public record RoutineTarget(Long targetItineraryId, String targetRouteId, boolean overridden, ZonedDateTime targetArrival,
                                ZonedDateTime alarmAt, ZonedDateTime departBy, List<ItineraryEstimate> estimates,
                                boolean stale, ZonedDateTime updatedAt) {
        public ItineraryEstimate target() {
            for (ItineraryEstimate e : estimates) if (e.itineraryId() != null && e.itineraryId().equals(targetItineraryId)) return e;
            return estimates.isEmpty() ? null : estimates.get(0);
        }
        public RouteEstimate targetRoute() {
            ItineraryEstimate t = target();
            return t == null ? null : t.targetRoute();
        }
    }

    private final RouteMapper routeMapper;
    private final BusService busService;
    private final SubwayTimetable subwayTimetable;

    public RoutineTargetResolver(RouteMapper routeMapper, BusService busService, SubwayTimetable subwayTimetable) {
        this.routeMapper = routeMapper;
        this.busService = busService;
        this.subwayTimetable = subwayTimetable;
    }

    /**
     * 오늘의 대상 경로·버스를 결정한다.
     * @param overrideItineraryId 사용자가 오늘만 바꾼 경로 (없으면 null)
     * @param overrideRouteId     그 경로에서 바꾼 노선 (없으면 null → 규칙대로)
     * @param useRealtime         실시간 보정 사용 여부 (미리보기는 false)
     */
    public RoutineTarget resolve(Routine r, Long overrideItineraryId, String overrideRouteId, boolean useRealtime) {
        ZonedDateTime now = TimeUtil.now();
        LocalDate today = now.toLocalDate();
        LocalTime board = parseOr(r.getBoardTime(), LocalTime.of(9, 0));
        ZonedDateTime boardAt = ZonedDateTime.of(today, board, TimeUtil.SEOUL);
        boolean inWindow = useRealtime
                && !now.isBefore(boardAt.minusMinutes(REALTIME_WINDOW_MIN))
                && now.isBefore(boardAt.plusMinutes(REALTIME_GRACE_MIN));
        boolean stale = false;
        ZonedDateTime updatedAt = now;
        List<ItineraryEstimate> estimates = new ArrayList<>();
        for (RoutineItinerary it : r.getItineraries()) {
            Leg first = it.firstTransitLeg();
            if (first == null) continue;
            int walk = Math.max(0, (it.getWalkToFirstMin() == null ? 0 : it.getWalkToFirstMin()) + r.getWalkAdjustMin());
            if (first.isBus()) {
                List<RouteEstimate> routes = new ArrayList<>();
                for (LegRoute lr : it.usableRoutes(it.firstTransitIdx())) {
                    Route route = routeMapper.findById(lr.routeId());
                    if (route == null) continue;
                    ZonedDateTime scheduled = scheduledArrival(route, lr.fromSeq(), r.getBoardTime(), today);
                    Arrival chosen = null, firstArr = null;
                    if (inWindow && lr.fromStopId() != null) {
                        RouteState state = busService.stateOf(route.getRouteId()).orElse(null);
                        if (state != null) {
                            stale |= state.stale();
                            if (state.updatedAt().isBefore(updatedAt)) updatedAt = state.updatedAt();
                            for (Arrival a : busService.arrivalsForRoute(route, state, lr.fromStopId())) {
                                if (a.arrivalAt() == null) continue;
                                ZonedDateTime at = ZonedDateTime.parse(a.arrivalAt());
                                if (firstArr == null) firstArr = a;
                                if (!at.isAfter(boardAt) && (chosen == null || at.isAfter(ZonedDateTime.parse(chosen.arrivalAt())))) chosen = a;
                            }
                        }
                    }
                    ZonedDateTime arrival = chosen != null
                            ? ZonedDateTime.parse(chosen.arrivalAt()).withZoneSameInstant(TimeUtil.SEOUL) : scheduled;
                    // live: 대상으로 고른 차가 있으면 그 차, 없으면 화면 표시용으로 가장 가까운 차
                    routes.add(new RouteEstimate(route, lr.fromSeq(), scheduled, chosen != null ? chosen : firstArr, arrival, chosen != null));
                }
                if (routes.isEmpty()) continue; // 매칭된 노선이 하나도 없는 경로는 알람 대상에서 제외
                RouteEstimate target = null;
                if (overrideRouteId != null && it.getId() != null && it.getId().equals(overrideItineraryId)) {
                    for (RouteEstimate e : routes) if (e.routeId().equals(overrideRouteId)) target = e;
                }
                if (target == null) target = pickLatestRoute(routes);
                estimates.add(new ItineraryEstimate(it, routes, target, target.arrival(), target.arrival().minusMinutes(walk),
                        target.realtime() ? "실시간" : "배차 추정"));
            } else {
                ZonedDateTime arrival = subwayTimetable.lastTrainBefore(first.line(),
                        first.from() == null ? null : first.from().stopId(), first.from() == null ? null : first.from().name(), board, today);
                estimates.add(new ItineraryEstimate(it, List.of(), null, arrival, arrival.minusMinutes(walk), subwayTimetable.basis()));
            }
        }
        return build(r, estimates, overrideItineraryId, stale, updatedAt);
    }

    /** 순수 계산: 경로 추정 목록 → 대상 경로·알람 시각 (규칙 A′ + 수동 변경) */
    public static RoutineTarget build(Routine r, List<ItineraryEstimate> estimates, Long overrideItineraryId,
                                      boolean stale, ZonedDateTime updatedAt) {
        if (estimates.isEmpty()) return null;
        ItineraryEstimate target = null;
        boolean overridden = false;
        if (overrideItineraryId != null) {
            for (ItineraryEstimate e : estimates) if (overrideItineraryId.equals(e.itineraryId())) { target = e; overridden = true; }
        }
        if (target == null) target = pickLatestItinerary(estimates);
        int notify = r.getNotifyMin() == null ? 0 : r.getNotifyMin();
        return new RoutineTarget(target.itineraryId(), target.targetRouteId(), overridden, target.arrival(),
                target.departBy().minusMinutes(notify), target.departBy(), estimates, stale, updatedAt);
    }

    /** 규칙 A: 가장 늦게 도착하는 노선 추정. 같으면 앞에 있는 것 */
    public static RouteEstimate pickLatestRoute(List<RouteEstimate> estimates) {
        RouteEstimate best = null;
        for (RouteEstimate e : estimates) {
            if (e.arrival() == null) continue;
            if (best == null || e.arrival().isAfter(best.arrival())) best = e;
        }
        return best != null ? best : estimates.get(0);
    }

    /** 규칙 A′: 집에서 가장 늦게 나가도 되는 경로. 같으면 앞(priority 순)에 있는 것 */
    public static ItineraryEstimate pickLatestItinerary(List<ItineraryEstimate> estimates) {
        ItineraryEstimate best = null;
        for (ItineraryEstimate e : estimates) {
            if (e.departBy() == null) continue;
            if (best == null || e.departBy().isAfter(best.departBy())) best = e;
        }
        return best != null ? best : estimates.get(0);
    }

    /**
     * 시간표(headway)로 추정한 "희망 탑승 시각 이전 마지막 버스"의 정류장 도착 시각.
     *   기점 출발 시각 = firstBus + k·headway, 정류장 도착 = 기점 출발 + (seq−1)×90초.
     *   boardTime 이하인 가장 늦은 도착을 고른다. 첫차보다 이르면 첫차 도착.
     * @param stopSeq 승차 정류장의 노선 내 순번 (모르면 null → 기점 출발 시각 그대로)
     */
    public static ZonedDateTime scheduledArrival(Route route, Integer stopSeq, String boardTime, LocalDate date) {
        LocalTime board = parseOr(boardTime, LocalTime.of(9, 0));
        int headway = route != null && route.getHeadwayMin() != null && route.getHeadwayMin() > 0
                ? route.getHeadwayMin() : DEFAULT_HEADWAY_MIN;
        LocalTime first = route != null ? TimeUtil.parseHHmm(route.getFirstBus()) : null;
        if (first == null) first = LocalTime.of(5, 0);
        int boardMin = board.toSecondOfDay() / 60;
        int firstMin = first.toSecondOfDay() / 60;
        int offsetMin = stopSeq == null ? 0 : (int) Math.round(Math.max(0, stopSeq - 1) * BusService.SEC_PER_STOP / 60.0);
        int firstArrival = firstMin + offsetMin;
        int arrivalMin;
        if (boardMin <= firstArrival) {
            arrivalMin = firstArrival; // 첫차보다 이르면 첫차
        } else {
            arrivalMin = firstArrival + ((boardMin - firstArrival) / headway) * headway;
        }
        return ZonedDateTime.of(date, LocalTime.of(Math.floorMod(arrivalMin / 60, 24), Math.floorMod(arrivalMin, 60)), TimeUtil.SEOUL);
    }

    private static LocalTime parseOr(String hhmm, LocalTime dflt) {
        LocalTime t = TimeUtil.parseHHmm(hhmm);
        return t != null ? t : dflt;
    }
}
