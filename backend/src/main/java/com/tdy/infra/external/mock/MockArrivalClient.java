package com.tdy.infra.external.mock;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import com.tdy.domain.bus.dto.Bus;
import com.tdy.domain.bus.dto.StopArrival;
import com.tdy.domain.route.dto.Route;
import com.tdy.domain.route.dto.RouteStop;
import com.tdy.domain.route.mapper.RouteMapper;
import com.tdy.domain.stop.dto.Stop;
import com.tdy.infra.external.ArrivalClient;
import com.tdy.infra.external.BusClient;

/**
 * MOCK 도착정보 클라이언트. 공공데이터 키가 없을 때 MockBusClient 의 가상 차량 위치로 도착 예정을 만든다.
 * 가상 차량은 정류장 하나를 MockBusClient.SEC_PER_STOP 초에 지나므로 "남은 정류장 수 × 그 시간" 이 실제 움직임과 맞는다.
 * 실제 API 처럼 노선마다 앞의 2대까지만 준다.
 */
public class MockArrivalClient implements ArrivalClient {

    private final RouteMapper routeMapper;
    private final BusClient busClient;

    public MockArrivalClient(RouteMapper routeMapper, BusClient busClient) {
        this.routeMapper = routeMapper;
        this.busClient = busClient;
    }

    @Override
    public List<StopArrival> fetchStopArrivals(Stop stop) {
        List<StopArrival> out = new ArrayList<>();
        for (Route r : routeMapper.findByStopId(stop.getStopId())) {
            RouteStop target = routeMapper.findStop(r.getRouteId(), stop.getStopId());
            if (target == null) continue;
            Map<Integer, String> nameBySeq = new HashMap<>();
            for (RouteStop rs : routeMapper.findStops(r.getRouteId())) nameBySeq.put(rs.getSeq(), rs.getName());
            List<Bus> coming = new ArrayList<>();
            for (Bus b : busClient.fetchBuses(r)) {
                if (b.stopSeq() != null && b.stopSeq() <= target.getSeq()) coming.add(b);
            }
            coming.sort(Comparator.comparing(Bus::stopSeq).reversed()); // 가까운 차부터
            List<StopArrival.Vehicle> vehicles = new ArrayList<>();
            for (Bus b : coming.subList(0, Math.min(2, coming.size()))) {
                int stopsBefore = target.getSeq() - b.stopSeq();
                vehicles.add(new StopArrival.Vehicle(b.vehicleId(), b.plateNo(), stopsBefore * MockBusClient.SEC_PER_STOP, stopsBefore,
                        nameBySeq.get(b.stopSeq()), b.remainSeat(), b.congestion(), Boolean.TRUE.equals(b.lowFloor()), b.doubleDecker()));
            }
            out.add(new StopArrival(stop.getStopId(), r.getRouteId(), target.getSeq(), vehicles));
        }
        return out;
    }
}
