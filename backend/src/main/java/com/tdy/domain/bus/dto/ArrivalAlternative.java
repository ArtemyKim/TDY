package com.tdy.domain.bus.dto;

/**
 * 만석 임박(warn) 버스의 대안 (API.md §3 Arrival.alternatives).
 * 같은 정류장에 오는 다른 광역(EXPRESS) 노선 중 목적지가 같거나 종점을 공유하고 예측 좌석이 3석 넘는 것.
 */
public record ArrivalAlternative(String routeId, String number, Integer arrivalSec, Integer predictedSeat) {
}
