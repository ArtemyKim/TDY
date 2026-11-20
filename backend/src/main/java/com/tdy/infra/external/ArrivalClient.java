package com.tdy.infra.external;

import java.util.List;

import com.tdy.domain.bus.dto.StopArrival;
import com.tdy.domain.stop.dto.Stop;

/**
 * 정류장 도착정보 조회 클라이언트 (EI-03, EI-06). 정류장 1건 호출로 그 정류장에 서는 노선들의 도착 예정을 받는다.
 * - MOCK 모드: MockArrivalClient (가상 차량 위치로 계산)
 * - LIVE 모드: RegionArrivalClient 가 정류장 region 에 따라 경기도/서울 API 로 분기
 */
public interface ArrivalClient {

    /** 정류장에 서는 노선별 도착 예정. 호출이 실패하면 ArrivalApiException. */
    List<StopArrival> fetchStopArrivals(Stop stop);
}
