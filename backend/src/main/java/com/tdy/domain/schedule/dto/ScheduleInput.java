package com.tdy.domain.schedule.dto;

import java.time.LocalDate;

import com.tdy.domain.transit.dto.Itinerary;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * 일정 등록·수정 본문 (API.md §11-1).
 * 장소·경로는 비어 있을 수 있다 (구글 캘린더에서 막 가져온 일정은 출발지·경로가 아직 없음).
 */
public record ScheduleInput(
        @Size(max = 60) String title,
        @Size(max = 9) String color,
        Boolean on,
        @NotNull LocalDate date,
        @NotBlank @Pattern(regexp = "^\\d{2}:\\d{2}$", message = "출발 시각은 HH:mm 형식이어야 합니다.") String time,
        @Valid SchedulePlace from,
        @Valid SchedulePlace to,
        Itinerary itinerary,
        @Size(max = 10) String source,
        Integer pre,
        Integer lead,
        @Size(max = 10) String src,
        @Size(max = 200) String gcalId) {
}
