package com.tdy.domain.bus.service;

import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

import org.springframework.stereotype.Service;

import com.tdy.batch.RouteSyncJob;
import com.tdy.domain.bus.dto.Arrival;
import com.tdy.domain.bus.dto.ArrivalAlternative;
import com.tdy.domain.bus.dto.Bus;
import com.tdy.domain.bus.dto.RouteBusesResponse;
import com.tdy.domain.bus.dto.RouteState;
import com.tdy.domain.bus.dto.StopArrival;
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
 * - 정류장 도착정보는 도착정보 API 값을 쓴다 (StopArrivalFetcher). 얻지 못하면 계산으로 대신하지 않고 NO_INFO / CALL_FAILED 로 알린다.
 * - Arrival 에 whereStopName / nextArrivalSec / capacity / warn / alternatives 를 채운다.
 */
@Service
public class BusService {

    /** 대안 노선 최대 개수 (API.md §3) */
    private static final int MAX_ALTERNATIVES = 2;
    /** 캐시가 비었을 때의 즉시 폴링을 다시 시도하기까지의 간격 */
    private static final long POLL_RETRY_GAP_MS = 30_000;
    /** 노선별 마지막 즉시 폴링 시각 (ms) */
    private final Map<String, Long> lastPollTry = new ConcurrentHashMap<>();

    private final BusStateCache cache;
    private final ActiveRouteRegistry registry;
    private final RealtimePollingJob pollingJob;
    private final StopArrivalFetcher arrivalFetcher;
    private final RouteMapper routeMapper;
    private final StopMapper stopMapper;
    private final SeatPredictor seatPredictor;
    private final HolidayService holidayService;
    private final RouteSyncJob syncJob;

    public BusService(BusStateCache cache, ActiveRouteRegistry registry, RealtimePollingJob pollingJob,
                      StopArrivalFetcher arrivalFetcher, RouteMapper routeMapper, StopMapper stopMapper, SeatPredictor seatPredictor,
                      HolidayService holidayService, RouteSyncJob syncJob) {
        this.syncJob = syncJob;
        this.cache = cache;
        this.registry = registry;
        this.pollingJob = pollingJob;
        this.arrivalFetcher = arrivalFetcher;
        this.routeMapper = routeMapper;
        this.stopMapper = stopMapper;
        this.seatPredictor = seatPredictor;
        this.holidayService = holidayService;
    }

    /**
     * 노선을 활성 등록하고 캐시 상태를 돌려준다. 캐시에 60초 안의 값이 없으면 즉시 폴링.
     * 즉시 폴링은 노선마다 30초에 한 번만 — 호출이 계속 실패할 때(한도 초과 등) 사용자 요청마다 외부 API 를 부르지 않게.
     */
    public Optional<RouteState> stateOf(String routeId) {
        // LIVE 모드: 실시간 위치의 정류장 순번을 DB 정류장과 맞추려면 실제 정류장 목록이 먼저 있어야 한다
        syncJob.ensureSynced(routeId);
        registry.touch(routeId);
        Optional<RouteState> s = cache.get(routeId);
        if (s.isEmpty()) {
            long now = System.currentTimeMillis();
            Long last = lastPollTry.get(routeId);
            if (last != null && now - last < POLL_RETRY_GAP_MS) return Optional.empty();
            lastPollTry.put(routeId, now);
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
        // 정류장 1건 조회로 모든 노선의 도착 예정을 받는다 (노선마다 위치를 폴링하지 않는다)
        StopArrivalFetcher.Result fetched = arrivalFetcher.get(stop);
        for (Route r : routes) {
            if (!"ALL".equals(filter) && !filter.equals(r.getTypeGroup())) continue;
            List<Arrival> forRoute = arrivalsForRoute(r, null, stopId);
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
        return new StopArrivalsResponse(stopId, arrivals, TimeUtil.iso(fetched.fetchedAt()), fetched.failure() != null);
    }

    /**
     * 특정 노선·정류장의 도착 예정 목록 (루틴 엔진·즐겨찾기에서도 사용). 도착 빠른 순, 최대 2대 (도착정보 API 가 주는 만큼).
     * 도착 시간은 도착정보 API 값만 쓴다. 얻지 못하면 다른 값으로 대신 계산하지 않고 자리표시 1건을 돌려준다:
     *   호출 실패 → status CALL_FAILED (+failReason), 응답에 이 노선이 없음 → status NO_INFO.
     * 빈 목록 = 접근 중인 차가 없음 (호출측이 NO_BUS / DEPOT 으로 표시).
     * @param state 이 노선의 실시간 위치 (없으면 null). 도착정보에 좌석이 없을 때의 잔여 좌석과 앞차·뒤차 간격에만 쓴다
     */
    public List<Arrival> arrivalsForRoute(Route route, RouteState state, String stopId) {
        return arrivalsForRoute(route, state, stopId, false);
    }

    /**
     * 3·4번째 차까지 (루틴 알람용 — 탈 버스가 앞의 2대보다 뒤에 있을 수 있다). 도착정보 API 를 한 번 더 부른다:
     * 2번째 차가 지금 있는 정류장의 도착정보에서 그 뒤 2대를 찾고, 그 정류장에서 이 정류장까지 걸리는 시간(2번째 차의 도착 예정)을 더한다.
     * 2026-11-19 M4403 로 확인: 40분 앞 예측이 나중에 API 가 직접 준 값과 58초 차이.
     */
    public List<Arrival> arrivalsForRouteExtended(Route route, String stopId) {
        return arrivalsForRoute(route, null, stopId, true);
    }

    private List<Arrival> arrivalsForRoute(Route route, RouteState state, String stopId, boolean extend) {
        RouteStop target = routeMapper.findStop(route.getRouteId(), stopId);
        Stop stop = target == null ? null : stopMapper.findById(stopId);
        if (stop == null) return new ArrayList<>();
        StopArrivalFetcher.Result fetched = arrivalFetcher.get(stop);
        if (fetched.failure() != null) {
            return List.of(Arrival.noInfo(route.getRouteId(), route.getNumber(), route.getType(), route.getTypeGroup(),
                    route.getDestination(), "CALL_FAILED", fetched.failure().name()));
        }
        StopArrival row = fetched.find(route.getRouteId(), target.getSeq());
        if (row == null) {
            // 기점(1~2번째)은 앞에 올 차가 없는 게 정상이라 응답에 없어도 "차고지 출발 대기"(빈 목록)로 본다
            if (target.getSeq() <= 2) return new ArrayList<>();
            return List.of(Arrival.noInfo(route.getRouteId(), route.getNumber(), route.getType(), route.getTypeGroup(),
                    route.getDestination(), "NO_INFO", null));
        }

        List<StopArrival.Vehicle> vehicles = new ArrayList<>(row.vehicles());
        if (extend && vehicles.size() == 2) vehicles.addAll(upstreamVehicles(route, target, fetched, vehicles));

        boolean express = route.isExpressGroup();
        // 실시간 위치: 도착정보에 좌석이 없는 광역버스(서울 정류장 응답)만 새로 조회하고, 그 외에는 이미 있는 값만 쓴다
        RouteState located = state;
        if (located == null) {
            boolean seatMissing = express && vehicles.stream().anyMatch(v -> v.remainSeat() == null);
            located = seatMissing ? stateOf(route.getRouteId()).orElse(null) : cache.get(route.getRouteId()).orElse(null);
        }
        List<Bus> buses = located == null ? List.of() : located.buses();

        ZonedDateTime now = TimeUtil.now();
        boolean holiday = holidayService.isHoliday(now.toLocalDate());
        long elapsed = java.time.Duration.between(fetched.fetchedAt(), now).getSeconds();
        List<Arrival> out = new ArrayList<>();
        for (StopArrival.Vehicle v : vehicles) {
            Bus b = buses.stream().filter(x -> x.vehicleId().equals(v.vehicleId())).findFirst().orElse(null);
            // 조회 시각 기준 값이므로 그 뒤 흐른 시간만큼 뺀다
            int arrivalSec = (int) Math.max(0, v.arrivalSec() - elapsed);
            ZonedDateTime arrivalAt = now.plusSeconds(arrivalSec);
            Integer seat = v.remainSeat() != null ? v.remainSeat() : (b != null ? b.remainSeat() : null);
            Integer currentSeq = v.stopsBefore() != null ? Integer.valueOf(target.getSeq() - v.stopsBefore()) : (b != null ? b.stopSeq() : null);
            Integer predicted = null;
            if (express && seat != null && currentSeq != null) {
                // 앞차·뒤차: 실시간 위치가 있으면 노선 전체 차량에서, 없으면 도착정보의 두 차량에서 찾는다
                List<Integer> seqs = new ArrayList<>();
                if (!buses.isEmpty()) {
                    for (Bus x : buses) if (x.stopSeq() != null) seqs.add(x.stopSeq());
                } else {
                    for (StopArrival.Vehicle o : vehicles) if (o.stopsBefore() != null) seqs.add(target.getSeq() - o.stopsBefore());
                }
                Integer ahead = seqs.stream().filter(s -> s > currentSeq).min(Integer::compare).orElse(null);
                Integer behind = seqs.stream().filter(s -> s < currentSeq).max(Integer::compare).orElse(null);
                PredictionInput in = new PredictionInput(route.getRouteId(), route.getNumber(), v.vehicleId(),
                        seat, currentSeq, target.getSeq(), arrivalAt.getHour(),
                        arrivalAt.getDayOfWeek().getValue(), holiday, ahead, behind,
                        v.doubleDecker() || (b != null && b.doubleDecker()));
                predicted = seatPredictor.predict(in).predictedSeat();
            }
            // LOCAL(일반·간선·지선·마을)은 좌석 대신 혼잡도만 내려준다 (API.md §3)
            Integer remain = express ? seat : null;
            String congestion = v.congestion() != null ? v.congestion()
                    : (b != null && b.congestion() != null ? b.congestion() : Bus.congestionOf(seat));
            out.add(new Arrival(route.getRouteId(), route.getNumber(), route.getType(), route.getTypeGroup(),
                    route.getDestination(), v.vehicleId(), v.stopsBefore(), v.whereStopName(),
                    arrivalSec, TimeUtil.iso(arrivalAt), null, remain, predicted, congestion,
                    Arrival.warnOf(predicted), List.of(), "ARRIVING", null));
        }
        out.sort(Comparator.comparing(Arrival::arrivalSec));
        // 다음 차: 도착정보의 2번째 차. 없으면 null (배차 간격으로 추정하지 않는다)
        for (int i = 0; i + 1 < out.size(); i++) {
            out.set(i, out.get(i).withNextArrivalSec(out.get(i + 1).arrivalSec()));
        }
        return out;
    }

    /** 3·4번째 차: 2번째 차가 있는 정류장 기준 도착 예정을 이 정류장 기준으로 바꿔서 돌려준다. 못 구하면 빈 목록 */
    private List<StopArrival.Vehicle> upstreamVehicles(Route route, RouteStop target, StopArrivalFetcher.Result fetched,
                                                       List<StopArrival.Vehicle> known) {
        StopArrival.Vehicle second = known.get(1);
        if (second.stopsBefore() == null || second.stopsBefore() <= 0) return List.of();
        int upSeq = target.getSeq() - second.stopsBefore();
        RouteStop upRouteStop = routeMapper.findStops(route.getRouteId()).stream()
                .filter(s -> s.getSeq() != null && s.getSeq() == upSeq).findFirst().orElse(null);
        Stop up = upRouteStop == null ? null : stopMapper.findById(upRouteStop.getStopId());
        if (up == null) return List.of();
        StopArrivalFetcher.Result upFetched = arrivalFetcher.get(up);
        StopArrival upRow = upFetched.failure() != null ? null : upFetched.find(route.getRouteId(), upSeq);
        if (upRow == null) return List.of();
        // 그 정류장 → 이 정류장 소요 시간 = 2번째 차의 도착 예정 (2번째 차가 그 정류장에 아직 닿기 전이면 그만큼 뺀다)
        int secondAtUp = upRow.vehicles().stream().filter(v -> java.util.Objects.equals(v.vehicleId(), second.vehicleId()))
                .mapToInt(StopArrival.Vehicle::arrivalSec).findFirst().orElse(0);
        long travel = second.arrivalSec() - secondAtUp
                + java.time.Duration.between(fetched.fetchedAt(), upFetched.fetchedAt()).getSeconds(); // 두 조회의 시각 차이 보정
        List<StopArrival.Vehicle> out = new ArrayList<>();
        for (StopArrival.Vehicle v : upRow.vehicles()) {
            if (known.stream().anyMatch(k -> java.util.Objects.equals(k.vehicleId(), v.vehicleId()))) continue;
            out.add(new StopArrival.Vehicle(v.vehicleId(), v.plateNo(), (int) (v.arrivalSec() + travel),
                    v.stopsBefore() == null ? null : v.stopsBefore() + second.stopsBefore(), v.whereStopName(),
                    v.remainSeat(), v.congestion(), v.lowFloor(), v.doubleDecker()));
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
        return arrivalsForRoute(r, null, stopId);
    }

    public Optional<Bus> findBus(String routeId, String vehicleId) {
        return stateOf(routeId).flatMap(s -> s.buses().stream().filter(b -> b.vehicleId().equals(vehicleId)).findFirst());
    }
}
