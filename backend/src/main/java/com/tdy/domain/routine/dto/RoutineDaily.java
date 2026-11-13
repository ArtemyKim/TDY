package com.tdy.domain.routine.dto;

import java.time.LocalDate;
import java.time.OffsetDateTime;

/**
 * routine_daily 한 행: 오늘의 루틴 상태 (DB.md). UNIQUE(routine_id, date).
 * 수동 대상 변경(target_itinerary_id + target_route_id / target_overridden), 알림 발송 시각, 출발 확인, 탑승 결과와 그때의 좌석 정보.
 */
public class RoutineDaily {
    private Long id;
    private Long routineId;
    private LocalDate date;
    private Long targetItineraryId;
    private String targetRouteId;
    private Boolean targetOverridden;
    private OffsetDateTime departSentAt;
    private OffsetDateTime departedAt;
    private OffsetDateTime boardingCheckSentAt;
    private String boardingResult;
    private String targetVehicleId;
    private OffsetDateTime targetArrivalAt;
    private Integer currentSeat;
    private Integer predictedSeat;

    public boolean overridden() { return Boolean.TRUE.equals(targetOverridden) && targetItineraryId != null; }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public Long getRoutineId() { return routineId; }
    public void setRoutineId(Long routineId) { this.routineId = routineId; }
    public LocalDate getDate() { return date; }
    public void setDate(LocalDate date) { this.date = date; }
    public Long getTargetItineraryId() { return targetItineraryId; }
    public void setTargetItineraryId(Long targetItineraryId) { this.targetItineraryId = targetItineraryId; }
    public String getTargetRouteId() { return targetRouteId; }
    public void setTargetRouteId(String targetRouteId) { this.targetRouteId = targetRouteId; }
    public Boolean getTargetOverridden() { return targetOverridden; }
    public void setTargetOverridden(Boolean targetOverridden) { this.targetOverridden = targetOverridden; }
    public OffsetDateTime getDepartSentAt() { return departSentAt; }
    public void setDepartSentAt(OffsetDateTime departSentAt) { this.departSentAt = departSentAt; }
    public OffsetDateTime getDepartedAt() { return departedAt; }
    public void setDepartedAt(OffsetDateTime departedAt) { this.departedAt = departedAt; }
    public OffsetDateTime getBoardingCheckSentAt() { return boardingCheckSentAt; }
    public void setBoardingCheckSentAt(OffsetDateTime boardingCheckSentAt) { this.boardingCheckSentAt = boardingCheckSentAt; }
    public String getBoardingResult() { return boardingResult; }
    public void setBoardingResult(String boardingResult) { this.boardingResult = boardingResult; }
    public String getTargetVehicleId() { return targetVehicleId; }
    public void setTargetVehicleId(String targetVehicleId) { this.targetVehicleId = targetVehicleId; }
    public OffsetDateTime getTargetArrivalAt() { return targetArrivalAt; }
    public void setTargetArrivalAt(OffsetDateTime targetArrivalAt) { this.targetArrivalAt = targetArrivalAt; }
    public Integer getCurrentSeat() { return currentSeat; }
    public void setCurrentSeat(Integer currentSeat) { this.currentSeat = currentSeat; }
    public Integer getPredictedSeat() { return predictedSeat; }
    public void setPredictedSeat(Integer predictedSeat) { this.predictedSeat = predictedSeat; }
}
