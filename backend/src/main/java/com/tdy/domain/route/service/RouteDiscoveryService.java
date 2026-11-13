package com.tdy.domain.route.service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import com.tdy.domain.route.dto.Route;
import com.tdy.domain.route.mapper.RouteMapper;
import com.tdy.global.config.TdyProperties;
import com.tdy.infra.external.gyeonggi.GyeonggiBusClient;
import com.tdy.infra.external.seoul.SeoulBusClient;

/**
 * 노선 검색 시 공공데이터에서 노선을 찾아 DB 에 등록하는 서비스 (FR-02 "서울·경기 노선 전체 대상").
 *
 * DB(routes)에는 시드 5개 + 지금까지 검색된 노선만 있다. LIVE 모드에서 번호로 검색하면
 *   1) 경기도 getBusRouteListv2 + 서울 getBusRouteList 를 호출해 일치하는 노선을 받고
 *   2) 처음 보는 노선은 routes 에 넣는다 (정류장은 RouteSyncJob.ensureSynced 가 노선을 열 때 채움)
 *   3) DB 결과와 합쳐 돌려준다.
 * MOCK 모드이거나 API 가 실패하면 DB 결과만 돌려준다.
 * 같은 검색어를 짧은 시간에 반복 호출해도 API 를 매번 부르지 않도록 검색어별 1분 캐시를 둔다.
 */
@Service
public class RouteDiscoveryService {

    private static final Logger log = LoggerFactory.getLogger(RouteDiscoveryService.class);
    private static final long CACHE_MS = 60_000;

    private final TdyProperties props;
    private final RouteMapper routeMapper;
    private final GyeonggiBusClient gyeonggi;
    private final SeoulBusClient seoul;
    private final Map<String, Long> recentKeywords = new LinkedHashMap<>();

    public RouteDiscoveryService(TdyProperties props, RouteMapper routeMapper,
                                 GyeonggiBusClient gyeonggi, SeoulBusClient seoul) {
        this.props = props;
        this.routeMapper = routeMapper;
        this.gyeonggi = gyeonggi;
        this.seoul = seoul;
    }

    /** 번호로 검색. LIVE 모드면 공공데이터도 조회해 새 노선을 DB 에 등록한 뒤 DB 에서 다시 읽는다. */
    public List<Route> searchByNumber(String number) {
        String k = number == null ? "" : number.trim();
        if (k.isEmpty()) return routeMapper.findAll();
        // 마스터 CSV 로 전체 노선이 DB 에 있으므로 기본은 DB 만 검색. tdy.sync.live-discovery=true 일 때만 공공데이터 조회
        if (props.getSync().isLiveDiscovery() && !props.isMockMode() && k.length() >= 2 && !recentlySearched(k)) {
            discover(k);
        }
        return routeMapper.findByNumber(k, 20);
    }

    private synchronized boolean recentlySearched(String k) {
        long now = System.currentTimeMillis();
        recentKeywords.values().removeIf(t -> now - t > CACHE_MS);
        if (recentKeywords.containsKey(k)) return true;
        recentKeywords.put(k, now);
        return false;
    }

    /** 공공데이터에서 찾은 노선 중 DB 에 없는 것을 등록 */
    private void discover(String keyword) {
        List<Route> found = new ArrayList<>();
        if (!props.getApi().getGyeonggiKey().isBlank()) {
            try { found.addAll(gyeonggi.fetchRouteList(keyword)); }
            catch (Exception e) { log.warn("[노선검색] 경기도 조회 실패 '{}': {}", keyword, e.toString()); }
        }
        if (!props.getApi().getSeoulKey().isBlank()) {
            try { found.addAll(seoul.fetchRouteList(keyword)); }
            catch (Exception e) { log.warn("[노선검색] 서울 조회 실패 '{}': {}", keyword, e.toString()); }
        }
        int added = 0;
        for (Route r : found) {
            if (r.getRouteId() == null || r.getRouteId().isBlank()) continue;
            if (routeMapper.findById(r.getRouteId()) != null) continue;
            if ("폐지".equals(r.getType())) continue;
            try {
                // 경기도 목록 API 는 기점/종점/배차를 주지 않는다 → 새 노선 20개까지는 상세를 바로 받아 채운다
                // (그 이상은 노선을 열 때 RouteSyncJob 이 채움). 화면에 "수원,화성 →" 처럼 반쪽만 보이던 원인.
                if ("GG".equals(r.getRegion()) && added < 20) {
                    try {
                        Route info = gyeonggi.fetchRouteInfo(r.getRouteId());
                        if (info != null) r = info;
                    } catch (Exception e) {
                        log.debug("[노선검색] 상세 조회 실패 {}: {}", r.getRouteId(), e.toString());
                    }
                }
                routeMapper.upsertRoute(r);
                added++;
            } catch (Exception e) {
                log.warn("[노선검색] 노선 등록 실패 {} {}: {}", r.getRouteId(), r.getNumber(), e.toString());
            }
        }
        if (added > 0) log.info("[노선검색] '{}' → 새 노선 {}건 등록 (정류장은 노선을 열 때 동기화)", keyword, added);
    }
}
