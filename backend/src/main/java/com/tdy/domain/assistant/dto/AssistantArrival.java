package com.tdy.domain.assistant.dto;

import com.tdy.domain.bus.dto.Arrival;

/**
 * 챗봇 도착 카드 (API.md §12-1). 노선 하나·정류장 하나의 가장 빠른 차 1건 + 다음 차(arrival.nextArrivalSec).
 * arrival.status 가 NO_BUS / DEPOT 이면 도착 시간·좌석은 null.
 */
public record AssistantArrival(String stopId, String stopName, Arrival arrival, String updatedAt, boolean stale) {
}
