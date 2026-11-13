package com.tdy.domain.bus.service;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import org.springframework.stereotype.Component;

import com.tdy.global.config.TdyProperties;

/**
 * 최근 N분(tdy.realtime.active-route-ttl-minutes) 안에 요청된 노선 ID 를 기억하는 레지스트리.
 * RealtimePollingJob 은 여기 등록된 "활성 노선"만 공공데이터 API 에 조회해 호출 한도를 아낀다 (NFR-01, API 한도 보호).
 */
@Component
public class ActiveRouteRegistry {

    private final Map<String, Instant> lastRequested = new ConcurrentHashMap<>();
    private final Duration ttl;

    public ActiveRouteRegistry(TdyProperties props) {
        this.ttl = Duration.ofMinutes(props.getRealtime().getActiveRouteTtlMinutes());
    }

    /** 노선을 활성 상태로 표시(갱신)한다. 조회 API 호출 시마다 부른다. */
    public void touch(String routeId) {
        if (routeId != null) lastRequested.put(routeId, Instant.now());
    }

    /** TTL 안에 요청된 노선 목록. 만료된 항목은 이때 제거한다. */
    public List<String> activeRouteIds() {
        Instant cutoff = Instant.now().minus(ttl);
        List<String> out = new ArrayList<>();
        for (Map.Entry<String, Instant> e : lastRequested.entrySet()) {
            if (e.getValue().isBefore(cutoff)) {
                lastRequested.remove(e.getKey());
            } else {
                out.add(e.getKey());
            }
        }
        return out;
    }

    public boolean isActive(String routeId) {
        Instant t = lastRequested.get(routeId);
        return t != null && t.isAfter(Instant.now().minus(ttl));
    }
}
