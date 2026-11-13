package com.tdy.domain.routine.dto;

import com.tdy.domain.transit.dto.Itinerary;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

/** 루틴 상태 변경 요청/응답 (API.md §9). FR-06/07 탑승 결과 수집, 오늘만 대상 변경. */
public final class BoardingDtos {
    private BoardingDtos() {}

    /** POST /routines/{id}/boarding. lat/lng 는 선택(현재 위치 → 대안 경로 출발점, 없으면 출발 정류장) */
    public record BoardingRequest(@NotBlank @Pattern(regexp = "BOARDED|MISSED|SKIPPED") String result, Double lat, Double lng) {}

    /** MISSED + failoverTransit 이면 alternative 에 대안 경로, 아니면 null */
    public record BoardingResponse(String result, Itinerary alternative) {}

    public record EnabledRequest(Boolean enabled) {}

    /** POST /routines/{id}/target — 오늘만 대상 경로(및 그 경로의 첫 버스 구간 노선)를 바꾼다. routeId 는 선택 */
    public record TargetRequest(@NotNull Long itineraryId, String routeId) {}
}
