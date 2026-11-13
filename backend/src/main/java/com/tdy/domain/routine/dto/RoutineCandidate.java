package com.tdy.domain.routine.dto;

import java.util.List;

import com.tdy.domain.bus.dto.Arrival;

/**
 * 루틴 상태의 후보 (API.md §9 RoutineStatus.candidates). 선택한 경로마다 하나.
 *  - itineraryId / firstMode / summary: 경로 식별·표시
 *  - routes: 첫 버스 구간에서 "탈 수 있는 노선" 각각의 실시간·도착 예상 (지하철 시작이면 비어 있고 busArrivalAt 만 시간표 기준)
 *  - busArrivalAt: 이 경로의 대상 버스(또는 지하철) 도착 예상(ISO), departBy: 집에서 나가야 하는 시각
 *  - isTarget: 오늘의 대상 경로, recommended: 대상 경로의 대상 노선이 만석 임박(≤3)이고 이 경로/노선이 더 여유 있을 때
 */
public record RoutineCandidate(Long itineraryId, String firstMode, String summary, List<RouteOption> routes,
                               String busArrivalAt, String departBy, boolean isTarget, boolean recommended, String reason) {

    /** 첫 버스 구간의 노선 하나 */
    public record RouteOption(String routeId, String number, String typeGroup, Arrival arrival, String busArrivalAt,
                              boolean isTarget, boolean recommended, String reason) {}
}
