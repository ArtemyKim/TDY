package com.tdy.domain.bus.service;

import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.springframework.stereotype.Service;

import com.tdy.batch.RouteSyncJob;
import com.tdy.domain.bus.dto.Arrival;
import com.tdy.domain.bus.dto.ArrivalAlternative;
import com.tdy.domain.bus.dto.Bus;
import com.tdy.domain.bus.dto.RouteBusesResponse;
import com.tdy.domain.bus.dto.RouteState;
import com.tdy.domain.bus.dto.StopArrivalsResponse;
import com.tdy.domain.holiday.service.HolidayService;
import com.tdy.domain.prediction.SeatPredictor;
import com.tdy.domain.prediction.dto.PredictionInput;
import com.tdy.domain.route.dto.Route;
import com.tdy.domain.route.dto.RouteStop;
import com.tdy.domain.route.mapper.RouteMapper;
import com.tdy.domain.stop.dto.Stop;
import com.tdy.domain.stop.mapper.StopMapper;
import com.tdy.global.common.TimeUtil;
import com.tdy.global.exception.BusinessException;
import com.tdy.global.exception.ErrorCode;

/**
 * 실시간 버스 조회 서비스 (FR-01, FR-04, FR-05, API.md §3·§4).
 * - 캐시(BusStateCache)에서 읽고 ActiveRouteRegistry 에 노선을 활성 등록한다. 캐시가 비어 있으면 즉시 1회 폴링.
 * - 정류장 도착정보는 캐시의 차량 위치 + 정류장 순번 차이로 계산한다 (정류장당 약 90초 가정).
 * - Arrival 에 whereStopName / nextArrivalSec / capacity / warn / alternatives 를 채운다.
 */
@Service
public class BusService {

    /** 정류장 하나를 지나는 데 걸리는 평균 시간(초). MOCK/보정 공통 가정값 */
    public static final int SEC_PER_STOP = 90;
    /** 대안 노선 최대 개수 (API.md §3) */
    private static final int MAX_ALTERNATIVES = 2;

    private final BusStateCache cache;
    private final ActiveRouteRegistry registry;
    private final RealtimePollingJob pollingJob;
    private final RouteMapper routeMapper;
    private final StopMapper stopMapper;
    private final SeatPredictor seatPredictor;
    private final HolidayService holidayService;
    private final RouteSyncJob syncJob;

    public BusService(BusStateCache cache, ActiveRouteRegistry registry, RealtimePollingJob pollingJob,
                      RouteMapper routeMapper, StopMapper stopMapper, SeatPredictor seatPredictor,
                      HolidayService holidayService, RouteSyncJob syncJob) {
        this.syncJob = syncJob;
        this.cache = cache;
        this.registry = registry;
        this.pollingJob = pollingJob;
        this.routeMapper = routeMapper;
        this.stopMapper = stopMapper;
        this.seatPredictor = seatPredictor;
        this.holidayService = holidayService;
    }

    /** 노선을 활성 등록하고 캐시 상태를 돌려준다. 캐시가 없으면 즉시 폴링. */
    public Optional<RouteState> stateOf(String routeId) {
        // LIVE 모드: 실시간 위치의 정류장 순번을 DB 정류장과 맞추려면 실제 정류장 목록이 먼저 있어야 한다
        syncJob.ensureSynced(routeId);
        registry.touch(routeId);
        Optional<RouteState> s = cache.get(routeId);
        if (s.isEmpty()) {
            RouteState polled = pollingJob.pollOne(routeId);
            return Optional.ofNullable(polled);
        }
        return s;
    }

    public RouteBusesResponse getRouteBuses(String routeId) {
        if (routeMapper.findById(routeId) == null) throw new BusinessException(ErrorCode.ROUTE_NOT_FOUND);
        RouteState s = stateOf(routeId).orElse(null);
        if (s == null) {
            return new RouteBusesResponse(routeId, List.of(), TimeUtil.iso(TimeUtil.now()), true);
        }
        return new RouteBusesResponse(routeId, s.buses(), TimeUtil.iso(s.updatedAt()), s.stale());
    }

    /**
     * 정류장을 지나는 모든 노선에 대해 아직 정류장에 도착하지 않은 차량의 도착 예정을 모은다 (도착 빠른 순).
     * @param typeFilter ALL | EXPRESS | LOCAL (null 이면 ALL)
     */
    public StopArrivalsResponse getStopArrivals(String stopId, String typeFilter) {
        Stop stop = stopMapper.findById(stopId);
        if (stop == null) throw new BusinessException(ErrorCode.STOP_NOT_FOUND);
        String filter = typeFilter == null || typeFilter.isBlank() ? "ALL" : typeFilter.toUpperCase();
        List<Route> routes = routeMapper.findByStopId(stopId);
        List<Arrival> arrivals = new ArrayList<>();
        ZonedDateTime oldest = null;
        boolean stale = false;
        for (Route r : routes) {
            if (!"ALL".equals(filter) && !filter.equals(r.getTypeGroup())) continue;
            RouteState s = stateOf(r.getRouteId()).orElse(null);
            List<Arrival> forRoute = List.of();
            if (s == null) {
                stale = true;
            } else {
                stale |= s.stale();
                if (oldest == null || s.updatedAt().isBefore(oldest)) oldest = s.updatedAt();
                forRoute = arrivalsForRoute(r, s, stopId);
            }
            // 정류장 화면은 노선당 1줄: 가장 빨리 오는 차만 (나머지는 노선 상세에서 보임).
            // 접근 중인 차가 없어도 노선은 보여 주되 status=NO_BUS (차고지 출발 전·운행 종료 등)
            if (forRoute.isEmpty()) {
                // 이 정류장이 노선의 1~2번째 정류장이면 앞에 올 차가 없는 게 정상 → "차고지 출발 대기"
                RouteStop here = routeMapper.findStop(r.getRouteId(), stopId);
                boolean depot = here != null && here.getSeq() <= 2;
                arrivals.add(Arrival.noBus(r.getRouteId(), r.getNumber(), r.getType(), r.getTypeGroup(), r.getDestination(), depot));
            } else {
                arrivals.add(forRoute.get(0)); // arrivalsForRoute 는 도착 빠른 순 + nextArrivalSec 채움
            }
        }
        arrivals = attachAlternatives(arrivals);
        // 도착 빠른 순, 접근 중인 차 없는 노선은 맨 뒤 (번호순)
        arrivals.sort(Comparator
                .comparing((Arrival a) -> a.arrivalSec() == null ? Integer.MAX_VALUE : a.arrivalSec())
                .thenComparing(Arrival::number));
        String updatedAt = TimeUtil.iso(oldest != null ? oldest : TimeUtil.now());
        return new StopArrivalsResponse(stopId, arrivals, updatedAt, stale);
    }

    /**
     * 특정 노선·정류장의 도착 예정 목록 (루틴 엔진·즐겨찾기에서도 사용). 도착 빠른 순.
     * nextArrivalSec 은 같은 노선의 다음 차, 마지막 차는 배차 간격(headwayMin)으로 추정한다.
     */
    public List<Arrival> arrivalsForRoute(Route route, RouteState state, String stopId) {
        RouteStop target = routeMapper.findStop(route.getRouteId(), stopId);
        List<Arrival> out = new ArrayList<>();
        if (target == null || state == null) return out;
        // 순번 → 정류장 이름 (whereStopName)
        Map<Integer, String> nameBySeq = new HashMap<>();
        for (RouteStop rs : routeMapper.findStops(route.getRouteId())) nameBySeq.put(rs.getSeq(), rs.getName());

        ZonedDateTime base = state.updatedAt();
        ZonedDateTime now = TimeUtil.now();
        boolean holiday = holidayService.isHoliday(now.toLocalDate());
        boolean express = route.isExpressGroup();
        long elapsed = java.time.Duration.between(base, now).getSeconds();
        for (Bus b : state.buses()) {
            if (b.stopSeq() == null || b.stopSeq() > target.getSeq()) continue; // 이미 지나간 차량
            int stopsBefore = target.getSeq() - b.stopSeq();
            // 수집 시각 기준으로 계산하고, 그 뒤 흐른 시간만큼 뺀다
            int arrivalSec = (int) Math.max(0, stopsBefore * SEC_PER_STOP - elapsed);
            ZonedDateTime arrivalAt = now.plusSeconds(arrivalSec);
            Integer predicted = null;
            if (express && b.remainSeat() != null) {
                PredictionInput in = new PredictionInput(route.getRouteId(), route.getNumber(), b.vehicleId(),
                        b.remainSeat(), b.stopSeq(), target.getSeq(), arrivalAt.getHour(),
                        arrivalAt.getDayOfWeek().getValue(), holiday,
                        PredictionInput.aheadOf(state.buses(), b.stopSeq()),
                        PredictionInput.behindOf(state.buses(), b.stopSeq()), b.doubleDecker());
                predicted = seatPredictor.predict(in).predictedSeat();
            }
            // LOCAL(일반·간선·지선·마을)은 좌석 대신 혼잡도만 내려준다 (API.md §3)
            Integer remain = express ? b.remainSeat() : null;
            String congestion = b.congestion() != null ? b.congestion() : Bus.congestionOf(b.remainSeat());
            out.add(new Arrival(route.getRouteId(), route.getNumber(), route.getType(), route.getTypeGroup(),
                    route.getDestination(), b.vehicleId(), stopsBefore, nameBySeq.get(b.stopSeq()),
                    arrivalSec, TimeUtil.iso(arrivalAt), null, remain, predicted, congestion,
                    Arrival.warnOf(predicted), List.of(), "ARRIVING"));
        }
        out.sort(Comparator.comparing(Arrival::arrivalSec));
        // 다음 차: 실시간 2번째 차, 마지막 차는 배차 간격 추정 (배차를 모르면 null)
        Integer headwaySec = route.getHeadwayMin() != null && route.getHeadwayMin() > 0 ? route.getHeadwayMin() * 60 : null;
        for (int i = 0; i < out.size(); i++) {
            Arrival a = out.get(i);
            Integer next = i + 1 < out.size() ? out.get(i + 1).arrivalSec()
                    : (headwaySec != null ? a.arrivalSec() + headwaySec : null);
            out.set(i, a.withNextArrivalSec(next));
        }
        return out;
    }

    /**
     * warn(예측 ≤3석) 인 광역버스에 대안을 붙인다: 같은 정류장의 다른 EXPRESS 노선 중
     * 목적지(destination)가 같거나 종점 정류장을 공유하고 예측 좌석이 3석 넘는 것, 도착 빠른 순 최대 2개.
     */
    public List<Arrival> attachAlternatives(List<Arrival> arrivals) {
        Map<String, String> lastStopByRoute = new HashMap<>();
        List<Arrival> out = new ArrayList<>(arrivals.size());
        for (Arrival a : arrivals) {
            if (!a.warn() || !"EXPRESS".equals(a.typeGroup())) { out.add(a); continue; }
            String myLast = lastStopOf(a.routeId(), lastStopByRoute);
            List<ArrivalAlternative> alts = new ArrayList<>();
            List<Arrival> sorted = new ArrayList<>(arrivals);
            sorted.removeIf(x -> x.arrivalSec() == null); // NO_BUS 는 대안이 될 수 없음
            sorted.sort(Comparator.comparing(Arrival::arrivalSec));
            for (Arrival o : sorted) {
                if (o.routeId().equals(a.routeId()) || !"EXPRESS".equals(o.typeGroup())) continue;
                if (o.predictedSeat() == null || o.predictedSeat() <= Arrival.WARN_SEAT) continue;
                boolean sameDest = o.destination() != null && o.destination().equals(a.destination());
                boolean sameLast = myLast != null && myLast.equals(lastStopOf(o.routeId(), lastStopByRoute));
                if (!sameDest && !sameLast) continue;
                if (alts.stream().anyMatch(x -> x.routeId().equals(o.routeId()))) continue; // 노선당 한 대
                alts.add(new ArrivalAlternative(o.routeId(), o.number(), o.arrivalSec(), o.predictedSeat()));
                if (alts.size() >= MAX_ALTERNATIVES) break;
            }
            out.add(a.withAlternatives(alts));
        }
        return out;
    }

    private String lastStopOf(String routeId, Map<String, String> memo) {
        return memo.computeIfAbsent(routeId, id -> {
            RouteStop last = routeMapper.findLastStop(id);
            return last == null ? null : last.getStopId();
        });
    }

    /** 노선+정류장 조합의 도착 목록 (루틴/예측/즐겨찾기 편의 메서드) */
    public List<Arrival> arrivalsFor(String routeId, String stopId) {
        Route r = routeMapper.findById(routeId);
        if (r == null) throw new BusinessException(ErrorCode.ROUTE_NOT_FOUND);
        RouteState s = stateOf(routeId).orElse(null);
        return arrivalsForRoute(r, s, stopId);
    }

    public Optional<Bus> findBus(String routeId, String vehicleId) {
        return stateOf(routeId).flatMap(s -> s.buses().stream().filter(b -> b.vehicleId().equals(vehicleId)).findFirst());
    }
}
