package com.tdy.domain.routine.dto;

import java.util.List;
import java.util.Map;

import com.tdy.domain.transit.dto.Itinerary;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * 루틴 등록/수정 요청 (API.md §9 RoutineInput). FR-06.
 *  from/to = 장소(이름·좌표), itineraries = POST /routines/candidates 가 돌려준 경로를 그대로(스냅샷) + 구간별로 고른 노선.
 *  walkAdjustMin = 도보 보정(±분, 기본 0). 도보 기본값은 경로 스냅샷의 첫 도보 구간.
 */
public record RoutineInput(
        @NotBlank @Size(max = 30) String name,
        @NotNull @Valid RoutinePlace from,
        @NotNull @Valid RoutinePlace to,
        @NotEmpty @Valid List<ItineraryChoice> itineraries,
        @NotBlank @Pattern(regexp = "\\d{2}:\\d{2}") String boardTime,
        @Min(-60) @Max(120) Integer walkAdjustMin,
        @NotNull @Min(0) @Max(120) Integer notifyMin,
        @NotEmpty List<@Pattern(regexp = "MON|TUE|WED|THU|FRI|SAT|SUN") String> days,
        @Pattern(regexp = "\\d{2}:\\d{2}") String widgetStartTime,
        Boolean departAlarm,
        Boolean boardingCheck,
        Boolean failoverTransit,
        Boolean alightAlarm,
        Boolean showOnMap,
        Boolean enabled) {

    /** 선택한 경로 하나: 스냅샷 + 구간 인덱스별 고른 노선 ID ({"1":["232000073"]}) */
    public record ItineraryChoice(@NotNull Itinerary itinerary, Map<String, List<String>> selectedRouteIds) {}

    public void applyTo(Routine r) {
        r.setName(name.trim());
        r.setFromName(from.name().trim());
        r.setFromLat(from.lat());
        r.setFromLng(from.lng());
        r.setToName(to.name().trim());
        r.setToLat(to.lat());
        r.setToLng(to.lng());
        r.setBoardTime(boardTime);
        r.setWalkAdjustMin(walkAdjustMin == null ? 0 : walkAdjustMin);
        r.setNotifyMin(notifyMin);
        r.setDays(days);
        r.setWidgetStartTime(widgetStartTime);
        r.setDepartAlarm(departAlarm == null || departAlarm);
        r.setBoardingCheck(boardingCheck == null || boardingCheck);
        r.setFailoverTransit(failoverTransit == null || failoverTransit);
        r.setAlightAlarm(alightAlarm == null || alightAlarm);
        r.setShowOnMap(showOnMap == null || showOnMap);
        r.setEnabled(enabled == null || enabled);
    }
}
