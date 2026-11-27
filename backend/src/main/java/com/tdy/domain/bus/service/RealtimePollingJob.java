package com.tdy.domain.bus.service;

import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import com.tdy.domain.bus.dto.Bus;
import com.tdy.domain.bus.dto.BusSnapshot;
import com.tdy.domain.bus.dto.RouteBusesResponse;
import com.tdy.domain.bus.dto.RouteState;
import com.tdy.domain.bus.mapper.BusSnapshotMapper;
import com.tdy.domain.route.dto.Route;
import com.tdy.domain.route.mapper.RouteMapper;
import com.tdy.global.common.TimeUtil;
import com.tdy.infra.external.BusClient;

/**
 * 실시간 폴링 잡 (NFR-01). 30초(tdy.realtime.poll-seconds)마다
 *   1) ActiveRouteRegistry + SSE 구독 중인 노선만 골라
 *   2) BusClient 로 차량 위치/좌석을 가져와 BusStateCache 에 넣고
 *   3) bus_snapshots 에 이력을 적재(SnapshotCollect)하고
 *   4) SSE 구독자에게 `buses` 이벤트를 보낸다.
 * API 오류 시 캐시의 마지막 정상값을 stale=true 로 유지한다 (NFR-02).
 */
@Component
public class RealtimePollingJob {

    private static final Logger log = LoggerFactory.getLogger(RealtimePollingJob.class);

    private final ActiveRouteRegistry registry;
    private final BusStateCache cache;
    private final SseHub sseHub;
    private final BusClient busClient;
    private final RouteMapper routeMapper;
    private final BusSnapshotMapper snapshotMapper;

    public RealtimePollingJob(ActiveRouteRegistry registry, BusStateCache cache, SseHub sseHub,
                              BusClient busClient, RouteMapper routeMapper, BusSnapshotMapper snapshotMapper) {
        this.registry = registry;
        this.cache = cache;
        this.sseHub = sseHub;
        this.busClient = busClient;
        this.routeMapper = routeMapper;
        this.snapshotMapper = snapshotMapper;
    }

    @Scheduled(fixedRateString = "#{${tdy.realtime.poll-seconds:30} * 1000}", initialDelay = 5000)
    public void poll() {
        Set<String> targets = new LinkedHashSet<>(registry.activeRouteIds());
        targets.addAll(sseHub.subscribedRouteIds());
        if (targets.isEmpty()) return;
        log.debug("실시간 폴링 대상 노선 {}건", targets.size());
        for (String routeId : targets) {
            pollOne(routeId);
        }
    }

    /** 노선 하나를 즉시 폴링한다. 첫 요청 시 캐시가 비어 있을 때 컨트롤러가 직접 호출한다. */
    public RouteState pollOne(String routeId) {
        Route route = routeMapper.findById(routeId);
        if (route == null) return null;
        try {
            List<Bus> buses = busClient.fetchBuses(route);
            RouteState state = new RouteState(routeId, buses, TimeUtil.now(), false);
            cache.put(state);
            saveSnapshots(routeId, buses);
            sseHub.publish(routeId, new RouteBusesResponse(routeId, buses, TimeUtil.iso(state.updatedAt()), false));
            return state;
        } catch (Exception e) {
            // NFR-02: 오류는 로그로 남기고 마지막 정상값을 stale 로 유지. 60초가 넘은 값은 캐시가 버리므로 빈 목록(stale)을 보낸다
            log.warn("실시간 버스 조회 실패 routeId={} ({}): {}", routeId, route.getNumber(), e.toString());
            cache.markStale(routeId);
            RouteState s = cache.get(routeId).orElse(null);
            sseHub.publish(routeId, s != null
                    ? new RouteBusesResponse(routeId, s.buses(), TimeUtil.iso(s.updatedAt()), true)
                    : new RouteBusesResponse(routeId, List.of(), TimeUtil.iso(TimeUtil.now()), true));
            return s;
        }
    }

    private void saveSnapshots(String routeId, List<Bus> buses) {
        if (buses.isEmpty()) return;
        try {
            OffsetDateTime now = OffsetDateTime.now();
            List<BusSnapshot> rows = new ArrayList<>();
            for (Bus b : buses) rows.add(BusSnapshot.of(routeId, b, now));
            snapshotMapper.insertAll(rows);
        } catch (Exception e) {
            log.warn("bus_snapshots 저장 실패 routeId={}: {}", routeId, e.toString());
        }
    }
}
