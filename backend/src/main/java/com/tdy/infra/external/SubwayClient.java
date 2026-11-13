package com.tdy.infra.external;

import java.util.List;

import com.tdy.domain.subway.dto.SubwayArrival;
import com.tdy.domain.subway.dto.TrainPosition;

/**
 * 지하철 실시간 도착/위치 클라이언트 인터페이스 (EI-09). MOCK/LIVE 구현체가 있다.
 */
public interface SubwayClient {

    /** 역 이름 기준 실시간 도착 정보 */
    List<SubwayArrival> fetchArrivals(String stationName);

    /** 호선 기준 열차 위치 */
    List<TrainPosition> fetchPositions(String line);
}
