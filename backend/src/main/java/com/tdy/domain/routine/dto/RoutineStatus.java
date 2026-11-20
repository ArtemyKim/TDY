package com.tdy.domain.routine.dto;

import java.util.List;

import com.tdy.domain.incident.model.IncidentImpact;

/**
 * GET /routines/{id}/status 응답 (API.md §9). 알림 화면/위젯용.
 * phase: IDLE | WIDGET | ALARM_SENT | DEPARTED | ARRIVING | BOARDING_CHECK | DONE
 * arrivalInfo: REALTIME(도착정보로 정한 버스) | ESTIMATE(실시간 구간 전 — 시간표 추정 시각)
 *   | NO_INFO(버스 도착 정보 없음) | CALL_FAILED(호출 실패) — 둘 다 busArrivalAt null, alarmAt·departBy 는 희망 탑승 시각 기준 | TIMETABLE(지하철 시작)
 */
public record RoutineStatus(Routine routine, String today, String phase, Long targetItineraryId, String targetRouteId, boolean targetOverridden,
                            List<RoutineCandidate> candidates, String alarmAt, String departBy, String busArrivalAt,
                            List<IncidentImpact> incidents, String updatedAt, boolean stale, String arrivalInfo) {
}
