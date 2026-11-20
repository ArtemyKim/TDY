package com.tdy.domain.routine.service;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.List;

import org.springframework.stereotype.Component;

import com.tdy.domain.bus.dto.Arrival;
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
 *                     도착하는 마지막 버스를 정한다. 가장 늦게 오는 것 = 그 경로의 대상 버스.
 *                     - 실시간 구간 전 (탑승 30분 전까지): 시간표(첫차 + 배차 간격)로 추정 — 루틴 목록·등록 화면에 보여 줄 대략의 시각.
 *                     - 실시간 구간 (30분 전부터): 도착정보 API 로 찾는다 (4번째 차까지). 여기서 도착 정보를 얻지 못하면 시간표로 대신하지 않는다
 *                       — 대상 도착 = 희망 탑승 시각으로 두고 "버스 도착 정보 없음 / 호출 실패" 로 알린다.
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
    /** 시간표 추정에서 정류장 하나를 지나는 데 걸린다고 보는 시간(초). 실시간 구간 전의 대략적인 표시에만 쓴다 */
    private static final int ESTIMATE_SEC_PER_STOP = 90;
    /** 도착 시각의 근거 (ItineraryEstimate.basis). 정보 없음·호출 실패면 대상 도착 시각은 버스 도착이 아니라 희망 탑승 시각이다 */
    public static final String BASIS_REALTIME = "실시간";
    public static final String BASIS_ESTIMATE = "배차 추정";           // 실시간 구간 전 — 시간표(첫차 + 배차 간격) 추정
    public static final String BASIS_NO_INFO = "버스 도착 정보 없음";   // 조회는 됐지만 탈 버스가 보이지 않음
    public static final String BASIS_CALL_FAILED = "호출 실패";         // 도착정보 API 호출 실패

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
        /**
         * 대상 도착 시각의 근거: REALTIME(도착정보 API 로 정한 버스) | ESTIMATE(실시간 구간 전 — 시간표 추정) | NO_INFO(버스 도착 정보 없음)
         * | CALL_FAILED(호출 실패) | TIMETABLE(지하철 시작 경로). NO_INFO · CALL_FAILED 의 targetArrival 은 희망 탑승 시각이다.
         */
        public String arrivalInfo() {
            ItineraryEstimate t = target();
            if (t == null || t.targetRoute() == null) return "TIMETABLE";
            return switch (t.basis()) {
                case BASIS_REALTIME -> "REALTIME";
                case BASIS_ESTIMATE -> "ESTIMATE";
                case BASIS_CALL_FAILED -> "CALL_FAILED";
                default -> "NO_INFO";
            };
        }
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
        // 실시간 구간: 기본 30분 전부터. 도보 + 알림 분이 그보다 길면 알림 시각 전에 조회가 시작되도록 늘린다
        int notify = r.getNotifyMin() == null ? 0 : r.getNotifyMin();
        int windowMin = REALTIME_WINDOW_MIN;
        for (RoutineItinerary it : r.getItineraries()) {
            int walk = Math.max(0, (it.getWalkToFirstMin() == null ? 0 : it.getWalkToFirstMin()) + r.getWalkAdjustMin());
            windowMin = Math.max(windowMin, walk + notify + 5);
        }
        boolean inWindow = useRealtime
                && !now.isBefore(boardAt.minusMinutes(windowMin))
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
                boolean callFailed = false;
                for (LegRoute lr : it.usableRoutes(it.firstTransitIdx())) {
                    Route route = routeMapper.findById(lr.routeId());
                    if (route == null) continue;
                    ZonedDateTime scheduled = scheduledArrival(route, lr.fromSeq(), r.getBoardTime(), today);
                    Arrival chosen = null, firstArr = null;
                    if (inWindow && lr.fromStopId() != null) {
                        List<Arrival> list = busService.arrivalsForRoute(route, null, lr.fromStopId());
                        // 앞의 2대가 모두 희망 시각 이전에 오면 탈 버스는 그 뒤에 있을 수 있다 → 3·4번째 차까지 본다
                        if (list.size() == 2 && !arrivesAfter(list.get(1), boardAt)) {
                            list = busService.arrivalsForRouteExtended(route, lr.fromStopId());
                        }
                        for (Arrival a : list) {
                            if ("CALL_FAILED".equals(a.status())) { callFailed = true; stale = true; }
                            if (a.arrivalAt() == null) continue;
                            if (firstArr == null) firstArr = a;
                            if (!arrivesAfter(a, boardAt) && (chosen == null || arrivesAfter(a, ZonedDateTime.parse(chosen.arrivalAt())))) chosen = a;
                        }
                        // 4대가 모두 희망 시각 이전이면 탈 버스는 아직 보이지 않는 것 → 정하지 않는다 (보일 때까지 희망 시각 기준)
                        if (list.size() >= 4 && chosen == list.get(list.size() - 1)) chosen = null;
                    }
                    // 실시간 구간 안에서 탈 버스를 못 정했으면 null (시간표로 대신하지 않는다). 구간 전에는 시간표 추정
                    ZonedDateTime arrival = chosen != null
                            ? ZonedDateTime.parse(chosen.arrivalAt()).withZoneSameInstant(TimeUtil.SEOUL) : inWindow ? null : scheduled;
                    // live: 대상으로 고른 차가 있으면 그 차, 없으면 화면 표시용으로 가장 가까운 차
                    routes.add(new RouteEstimate(route, lr.fromSeq(), scheduled, chosen != null ? chosen : firstArr, arrival, chosen != null));
                }
                if (routes.isEmpty()) continue; // 매칭된 노선이 하나도 없는 경로는 알람 대상에서 제외
                RouteEstimate target = null;
                if (overrideRouteId != null && it.getId() != null && it.getId().equals(overrideItineraryId)) {
                    for (RouteEstimate e : routes) if (e.routeId().equals(overrideRouteId)) target = e;
                }
                if (target == null) target = pickLatestRoute(routes);
                if (target.arrival() != null) {
                    estimates.add(new ItineraryEstimate(it, routes, target, target.arrival(), target.arrival().minusMinutes(walk),
                            target.realtime() ? BASIS_REALTIME : BASIS_ESTIMATE));
                } else {
                    // 실시간 구간인데 탈 버스의 도착 정보가 없다 → 시간표로 추정하지 않고 희망 탑승 시각 기준으로 알린다
                    estimates.add(new ItineraryEstimate(it, routes, target, boardAt, boardAt.minusMinutes(walk),
                            callFailed ? BASIS_CALL_FAILED : BASIS_NO_INFO));
                }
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
     * 시간표(headway)로 추정한 "희망 탑승 시각 이전 마지막 버스"의 정류장 도착 시각. 실시간 구간 전의 대략적인 표시용.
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
        int offsetMin = stopSeq == null ? 0 : (int) Math.round(Math.max(0, stopSeq - 1) * ESTIMATE_SEC_PER_STOP / 60.0);
        int firstArrival = firstMin + offsetMin;
        int arrivalMin;
        if (boardMin <= firstArrival) {
            arrivalMin = firstArrival; // 첫차보다 이르면 첫차
        } else {
            arrivalMin = firstArrival + ((boardMin - firstArrival) / headway) * headway;
        }
        return ZonedDateTime.of(date, LocalTime.of(Math.floorMod(arrivalMin / 60, 24), Math.floorMod(arrivalMin, 60)), TimeUtil.SEOUL);
    }

    /** 이 차의 도착 예정이 t 보다 뒤인가 */
    private static boolean arrivesAfter(Arrival a, ZonedDateTime t) {
        return ZonedDateTime.parse(a.arrivalAt()).isAfter(t);
    }

    private static LocalTime parseOr(String hhmm, LocalTime dflt) {
        LocalTime t = TimeUtil.parseHHmm(hhmm);
        return t != null ? t : dflt;
    }
}
