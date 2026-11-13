package com.tdy.domain.routine.dto;

import java.util.List;

import com.tdy.domain.incident.model.IncidentImpact;

/**
 * GET /routines/{id}/status 응답 (API.md §9). 알림 화면/위젯용.
 * phase: IDLE | WIDGET | ALARM_SENT | DEPARTED | ARRIVING | BOARDING_CHECK | DONE
 */
public record RoutineStatus(Routine routine, String today, String phase, Long targetItineraryId, String targetRouteId, boolean targetOverridden,
                            List<RoutineCandidate> candidates, String alarmAt, String departBy, String busArrivalAt,
                            List<IncidentImpact> incidents, String updatedAt, boolean stale) {
}
