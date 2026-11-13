package com.tdy.batch;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import com.tdy.domain.route.dto.PathPoint;
import com.tdy.domain.route.dto.Route;
import com.tdy.domain.route.dto.RoutePathRow;
import com.tdy.domain.route.dto.RouteStop;
import com.tdy.domain.route.dto.RouteStopRow;
import com.tdy.domain.route.mapper.RouteMapper;
import com.tdy.domain.stop.dto.Stop;
import com.tdy.domain.stop.mapper.StopMapper;
import com.tdy.global.config.TdyProperties;
import com.tdy.infra.external.gyeonggi.GyeonggiBusClient;
import com.tdy.infra.external.seoul.SeoulBusClient;

/**
 * 노선/정류장 마스터 동기화 (EI-01, EI-04).
 * - MOCK 모드: 아무것도 하지 않는다 (시드 데이터 사용)
 * - LIVE 모드:
 *     · 서버 기동 직후 + 매일 03:10 : DB 의 모든 노선을 공공데이터로 갱신 (run)
 *     · 노선을 처음 열 때(ensureSynced) : 정류장 목록이 아직 없는 노선만 즉시 동기화
 *   시드 데이터의 정류장은 가짜라서, LIVE 모드에서는 실시간 위치의 정류장 순번(stationSeq)과 맞지 않는다.
 *   그래서 실시간 조회 전에 반드시 ensureSynced 로 실제 정류장 목록을 받아 둬야 한다.
 *   새 노선은 RouteDiscoveryService(검색 시 등록)가 routes 에 넣고, 정류장은 여기서 채운다.
 */
@Component
public class RouteSyncJob {

    private static final Logger log = LoggerFactory.getLogger(RouteSyncJob.class);

    private final TdyProperties props;
    private final RouteMapper routeMapper;
    private final StopMapper stopMapper;
    private final GyeonggiBusClient gyeonggi;
    private final SeoulBusClient seoul;
    /** 동시에 같은 노선을 두 번 동기화하지 않기 위한 진행중 목록 */
    private final Set<String> inProgress = ConcurrentHashMap.newKeySet();

    public RouteSyncJob(TdyProperties props, RouteMapper routeMapper, StopMapper stopMapper,
                        GyeonggiBusClient gyeonggi, SeoulBusClient seoul) {
        this.props = props;
        this.routeMapper = routeMapper;
        this.stopMapper = stopMapper;
        this.gyeonggi = gyeonggi;
        this.seoul = seoul;
    }

    /** 서버가 뜬 직후 한 번 — 요청 처리를 막지 않도록 별도 스레드에서 돌린다 */
    @EventListener(ApplicationReadyEvent.class)
    @org.springframework.core.annotation.Order(10) // MasterDataLoader(1) 다음
    public void onStartup() {
        if (props.isMockMode()) return;
        if (!props.getSync().isStartupFull()) {
            log.info("[RouteSyncJob] 기동 시 전체 동기화 비활성 (마스터 CSV 사용). 정류장 순서가 없는 노선만 매일 {}건씩 보완",
                    props.getSync().getDailyLimit());
            return;
        }
        Thread t = new Thread(this::run, "route-sync-startup");
        t.setDaemon(true);
        t.start();
    }

    /**
     * 노선의 정류장 목록이 DB 에 없으면(=아직 동기화 전) 지금 바로 받아 온다. LIVE 모드 전용.
     * 노선 상세·실시간 조회 전에 호출한다. 이미 있으면 아무것도 하지 않는다.
     */
    public void ensureSynced(String routeId) {
        if (props.isMockMode()) return;
        if (routeMapper.countStops(routeId) > 0) return;
        if (!inProgress.add(routeId)) return; // 다른 요청이 동기화 중
        try {
            Route r = routeMapper.findById(routeId);
            if (r != null) syncOne(r);
        } catch (Exception e) {
            log.warn("[RouteSyncJob] 노선 {} 즉시 동기화 실패: {}", routeId, e.toString());
        } finally {
            inProgress.remove(routeId);
        }
    }

    /** 매일 03:10 — 정류장 순서가 없는 노선만 일일 상한 안에서 보완 (전체 재동기화는 run() 을 직접 호출) */
    @Scheduled(cron = "0 10 3 * * *", zone = "Asia/Seoul")
    public void runDaily() {
        if (props.isMockMode()) return;
        List<Route> targets = routeMapper.findWithoutStops(props.getSync().getDailyLimit());
        if (targets.isEmpty()) {
            log.info("[RouteSyncJob] 보완할 노선 없음 (모든 노선에 정류장 순서 있음)");
            return;
        }
        log.info("[RouteSyncJob] 정류장 순서 없는 노선 {}건 보완 시작 (일일 상한 {})", targets.size(), props.getSync().getDailyLimit());
        int ok = 0;
        for (Route r : targets) {
            try { syncOne(r); ok++; }
            catch (Exception e) { log.warn("[RouteSyncJob] 노선 {} ({}) 보완 실패: {}", r.getRouteId(), r.getNumber(), e.toString()); }
        }
        log.info("[RouteSyncJob] 보완 완료 {}/{}", ok, targets.size());
    }

    /** 전체 노선 재동기화 — 수천 건이라 API 한도를 넘을 수 있으니 수동 또는 tdy.sync.startup-full=true 일 때만 */
    public void run() {
        if (props.isMockMode()) {
            log.info("[RouteSyncJob] MOCK 모드 — 시드 데이터 사용");
            return;
        }
        List<Route> routes = routeMapper.findAll();
        log.info("[RouteSyncJob] 노선 {}건 동기화 시작", routes.size());
        int ok = 0;
        for (Route r : routes) {
            try {
                syncOne(r);
                ok++;
            } catch (Exception e) {
                log.warn("[RouteSyncJob] 노선 {} ({}) 동기화 실패: {}", r.getRouteId(), r.getNumber(), e.toString());
            }
        }
        log.info("[RouteSyncJob] 완료 {}/{}", ok, routes.size());
    }

    @Transactional
    public void syncOne(Route r) {
        boolean isSeoul = "SEOUL".equalsIgnoreCase(r.getRegion());
        if (isSeoul && props.getApi().getSeoulKey().isBlank()) return;
        if (!isSeoul && props.getApi().getGyeonggiKey().isBlank()) return;

        List<RouteStop> stops;
        List<PathPoint> path = List.of();
        if (isSeoul) {
            List<Route> found = seoul.fetchRouteList(r.getNumber());
            Route info = found.stream().filter(x -> x.getRouteId().equals(r.getRouteId())).findFirst().orElse(null);
            if (info != null) upsertRoute(r, info);
            stops = seoul.fetchRouteStations(r.getRouteId());
            path = seoul.fetchRoutePath(r.getRouteId());
        } else {
            Route info = gyeonggi.fetchRouteInfo(r.getRouteId());
            if (info != null) upsertRoute(r, info);
            stops = gyeonggi.fetchRouteStations(r.getRouteId());
        }
        if (stops.isEmpty()) {
            log.warn("[RouteSyncJob] 노선 {} ({}) 정류장 0건 — routeId 가 공공데이터와 다를 수 있음", r.getRouteId(), r.getNumber());
            return;
        }

        OffsetDateTime now = OffsetDateTime.now();
        for (RouteStop s : stops) {
            Stop st = new Stop();
            st.setStopId(s.getStopId());
            st.setName(s.getName());
            st.setStopNumber(s.getStopNumber());
            st.setRegion(r.getRegion());
            st.setLat(s.getLat());
            st.setLng(s.getLng());
            st.setSyncedAt(now);
            stopMapper.upsert(st);
        }
        routeMapper.deleteRouteStops(r.getRouteId());
        for (RouteStop s : stops) {
            routeMapper.insertRouteStop(new RouteStopRow(r.getRouteId(), s.getStopId(), s.getSeq(), s.getDirection()));
        }
        if (path.isEmpty()) {
            path = stops.stream().map(s -> new PathPoint(s.getLat(), s.getLng())).toList();
        }
        routeMapper.deleteRoutePaths(r.getRouteId());
        int seq = 1;
        for (PathPoint p : path) {
            routeMapper.insertRoutePath(new RoutePathRow(r.getRouteId(), seq++, p.getLat(), p.getLng()));
        }
    }

    private void upsertRoute(Route existing, Route info) {
        Route r = new Route();
        r.setRouteId(existing.getRouteId());
        r.setNumber(info.getNumber() != null ? info.getNumber() : existing.getNumber());
        r.setRegion(existing.getRegion());
        r.setType(info.getType() != null ? info.getType() : existing.getType());
        r.setOrigin(info.getOrigin() != null ? info.getOrigin() : existing.getOrigin());
        r.setDestination(info.getDestination() != null ? info.getDestination() : existing.getDestination());
        r.setIsExpress(info.getIsExpress() != null ? info.getIsExpress() : existing.getIsExpress());
        r.setHeadwayMin(info.getHeadwayMin() != null ? info.getHeadwayMin() : existing.getHeadwayMin());
        r.setFirstBus(info.getFirstBus() != null ? info.getFirstBus() : existing.getFirstBus());
        r.setLastBus(info.getLastBus() != null ? info.getLastBus() : existing.getLastBus());
        r.setSyncedAt(OffsetDateTime.now());
        routeMapper.upsertRoute(r);
    }
}
