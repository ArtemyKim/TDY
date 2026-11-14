package com.tdy.domain.schedule.dto;

import jakarta.validation.constraints.Size;

/**
 * 일정의 출발/도착 장소 — 이름 + 좌표.
 * 루틴의 RoutinePlace 와 모양은 같지만 좌표가 없을 수 있다 (구글 캘린더에서 가져온 일정은 장소를 못 찾을 수 있음).
 */
public record SchedulePlace(@Size(max = 100) String name, Double lat, Double lng) {
}
