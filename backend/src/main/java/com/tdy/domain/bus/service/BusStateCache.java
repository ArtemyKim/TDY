package com.tdy.domain.bus.service;

import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

import org.springframework.stereotype.Component;

import com.tdy.domain.bus.dto.RouteState;
import com.tdy.global.common.TimeUtil;

/**
 * 노선별 실시간 버스 상태(위치·좌석)를 메모리에 두는 캐시.
 * - 조회 API(/routes/{id}/buses, 도착 정보의 좌석 보완, 예측)는 모두 여기서 읽는다.
 * - 폴링 실패 시 마지막 정상값을 stale=true 로 유지하되, 60초가 지나면 버린다 (NFR-02).
 * - 실시간 위치는 단기 캐시만 둔다 (NFR-07).
 */
@Component
public class BusStateCache {

    /** 이보다 오래된 값은 없는 것으로 본다 (폴링 2회분). 그 안에서 폴링이 실패한 값은 stale=true 로 보여 준다 */
    public static final int MAX_AGE_SEC = 60;

    private final Map<String, RouteState> states = new ConcurrentHashMap<>();

    /** 60초 안의 값만 돌려준다. 더 오래된 값은 지운다 — 몇 시간 전 위치·좌석이 지금 값처럼 보이지 않게 */
    public Optional<RouteState> get(String routeId) {
        RouteState s = states.get(routeId);
        if (s != null && s.updatedAt().isBefore(TimeUtil.now().minusSeconds(MAX_AGE_SEC))) {
            states.remove(routeId, s);
            return Optional.empty();
        }
        return Optional.ofNullable(s);
    }

    public void put(RouteState state) {
        states.put(state.routeId(), state);
    }

    /** 폴링 실패: 기존 값이 있으면 stale 로 표시만 한다 */
    public void markStale(String routeId) {
        RouteState s = states.get(routeId);
        if (s != null && !s.stale()) states.put(routeId, s.withStale(true));
    }

    public boolean contains(String routeId) {
        return states.containsKey(routeId);
    }
}
