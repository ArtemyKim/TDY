package com.tdy.infra.external.mock;

import java.time.Duration;
import java.time.Instant;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import com.tdy.domain.bus.dto.Bus;
import com.tdy.domain.route.dto.Route;
import com.tdy.domain.route.dto.RouteStop;
import com.tdy.domain.route.mapper.RouteMapper;
import com.tdy.global.common.TimeUtil;
import com.tdy.infra.external.BusClient;

/**
 * MOCK 버스 클라이언트. 공공데이터 키가 없을 때 시드 노선마다 가상 차량을 시뮬레이션한다.
 * - 노선당 3대, 정류장 순서를 따라 고르게 배치
 * - 약 90초마다 한 정류장씩 전진, 종점 도착 시 기점으로 돌아감
 * - 잔여 좌석은 25~40석에서 출발해 정류장마다 1~3석씩 감소(출퇴근 시간대는 더 빨리 감소)
 * - 혼잡도는 좌석 수에서 파생. 서울 간선(좌석정보 없는 노선)도 데모를 위해 좌석을 제공한다.
 * 결정적(deterministic)으로 동작하도록 시각을 기준으로 계산하므로 서버를 재시작해도 자연스럽게 이어진다.
 */
public class MockBusClient implements BusClient {

    /** 가상 차량이 정류장 하나를 지나는 시간(초). MockArrivalClient 가 같은 값으로 도착 예정을 만든다 */
    public static final int SEC_PER_STOP = 90;
    private static final int VEHICLES_PER_ROUTE = 3;

    private final RouteMapper routeMapper;
    /** 노선별 정류장 목록 캐시 (DB 를 매번 읽지 않도록) */
    private final Map<String, List<RouteStop>> stopsCache = new ConcurrentHashMap<>();
    /** 시뮬레이션 기준 시각 (서버 기동 시각을 15분 전으로 잡아 처음부터 차량이 노선 중간에 있도록) */
    private final Instant epoch = Instant.now().minus(Duration.ofMinutes(15));

    public MockBusClient(RouteMapper routeMapper) {
        this.routeMapper = routeMapper;
    }

    @Override
    public List<Bus> fetchBuses(Route route) {
        List<RouteStop> stops = stopsCache.computeIfAbsent(route.getRouteId(), routeMapper::findStops);
        List<Bus> out = new ArrayList<>();
        if (stops.isEmpty()) return out;
        int n = stops.size();
        long elapsedSec = Duration.between(epoch, Instant.now()).getSeconds();
        long stepsSinceEpoch = elapsedSec / SEC_PER_STOP;
        // 노선별로 고정된 의사난수 시드
        int seed = Math.abs(route.getRouteId().hashCode());
        ZonedDateTime now = TimeUtil.now();
        int hour = now.getHour();

        for (int v = 0; v < VEHICLES_PER_ROUTE; v++) {
            // 차량 v 의 시작 위치를 노선 길이에 고르게 분산
            int offset = (int) ((long) v * n / VEHICLES_PER_ROUTE);
            int lap = (int) ((stepsSinceEpoch + offset) / n);     // 몇 바퀴째인지
            int idx = (int) ((stepsSinceEpoch + offset) % n);     // 현재 정류장 index (0-based)
            RouteStop cur = stops.get(idx);

            // 같은 lap 동안 좌석 출발값 고정 (25~40)
            int startSeat = 25 + Math.abs((seed * 31 + v * 17 + lap * 7)) % 16;
            // 정류장당 감소량 1~3, 시간대 효과: 출퇴근 시간대는 +1
            int dropPerStop = 1 + Math.abs((seed + v + lap)) % 3;
            if (hour >= 7 && hour <= 9 || hour >= 17 && hour <= 19) dropPerStop = Math.min(3, dropPerStop + 1);
            if (hour < 6 || hour > 22) dropPerStop = 1;
            int seat = Math.max(0, startSeat - idx * dropPerStop);

            // 정류장 사이 진행 비율로 좌표 보간
            double frac = (elapsedSec % SEC_PER_STOP) / (double) SEC_PER_STOP;
            RouteStop next = stops.get(Math.min(idx + 1, n - 1));
            double lat = cur.getLat() + (next.getLat() - cur.getLat()) * frac;
            double lng = cur.getLng() + (next.getLng() - cur.getLng()) * frac;

            String plate = (route.getRegion().equals("GG") ? "경기70아" : "서울74사") + String.format("%04d", (seed % 900) + 100 + v * 11);
            out.add(new Bus(plate, plate, round6(lat), round6(lng), cur.getSeq(), cur.getStopId(),
                    seat, Bus.congestionOf(seat), v == 2, false));
        }
        return out;
    }

    private static double round6(double d) {
        return Math.round(d * 1_000_000d) / 1_000_000d;
    }
}
