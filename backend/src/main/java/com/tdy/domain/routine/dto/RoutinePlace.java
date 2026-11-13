package com.tdy.domain.routine.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** 루틴의 출발/도착 장소 (API.md §9 Place): 이름 + 좌표. 정류장이 아니라 집·회사 같은 장소 */
public record RoutinePlace(@NotBlank @Size(max = 100) String name, @NotNull Double lat, @NotNull Double lng) {
}
