package com.tdy.domain.routine.dto;

import java.util.List;

/** POST /routines/preview 응답 (API.md §9): 등록 화면 "예상 알림 08:40 · 1004 08:55 도착" — 선택 경로별 시간표 기준 추정 */
public record RoutinePreview(Integer targetIndex, String targetRouteId, String busArrivalAt, String departBy, String alarmAt,
                             List<PerItinerary> perItinerary) {
    /** index = 요청 itineraries 의 순서 */
    public record PerItinerary(int index, String firstMode, String summary, String routeId, String number, String busArrivalAt, String departBy) {}
}
