package com.tdy.infra.external;

import java.util.List;

import com.tdy.domain.bus.dto.Bus;
import com.tdy.domain.route.dto.Route;
import com.tdy.infra.external.gyeonggi.GyeonggiBusClient;
import com.tdy.infra.external.seoul.SeoulBusClient;

/**
 * LIVE 모드 BusClient. 노선의 region(GG | SEOUL)에 따라 경기도/서울 클라이언트로 분기한다.
 * 한쪽 키만 있는 경우 다른 지역 노선은 예외를 내고, 호출측이 stale 처리한다 (NFR-02).
 */
public class RegionBusClientRouter implements BusClient {

    private final GyeonggiBusClient gyeonggi; // null 이면 키 없음
    private final SeoulBusClient seoul;       // null 이면 키 없음

    public RegionBusClientRouter(GyeonggiBusClient gyeonggi, SeoulBusClient seoul) {
        this.gyeonggi = gyeonggi;
        this.seoul = seoul;
    }

    @Override
    public List<Bus> fetchBuses(Route route) {
        if ("SEOUL".equalsIgnoreCase(route.getRegion())) {
            if (seoul == null) throw new IllegalStateException("SEOUL_API_KEY 가 설정되지 않았습니다.");
            return seoul.fetchBuses(route);
        }
        if (gyeonggi == null) throw new IllegalStateException("GG_API_KEY 가 설정되지 않았습니다.");
        return gyeonggi.fetchBuses(route);
    }
}
