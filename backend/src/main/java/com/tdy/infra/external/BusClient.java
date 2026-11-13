package com.tdy.infra.external;

import java.util.List;

import com.tdy.domain.bus.dto.Bus;
import com.tdy.domain.route.dto.Route;

/**
 * 실시간 버스 위치 조회 클라이언트 인터페이스 (EI-02, EI-05).
 * - MOCK 모드: MockBusClient (시드 노선을 시뮬레이션)
 * - LIVE 모드: RegionBusClientRouter 가 노선 region 에 따라 경기도/서울 클라이언트로 분기
 * 구현체는 실패 시 예외를 던지고, 호출측(RealtimePollingJob)이 마지막 정상값을 유지한다 (NFR-02).
 */
public interface BusClient {

    /** 노선의 현재 운행 차량 목록. 실패하면 RuntimeException. */
    List<Bus> fetchBuses(Route route);
}
