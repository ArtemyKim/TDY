package com.tdy.domain.routine.dto;

import java.time.OffsetDateTime;
import java.util.Arrays;
import java.util.List;

import com.fasterxml.jackson.annotation.JsonIgnore;

/**
 * routines 한 행 + 선택 경로(routine_itineraries) + 표시용 필드 (API.md §9 Routine = { id, name, from, to, itineraries, alarmTime, ... }). FR-06.
 * DB 의 days 는 'MON,TUE' 문자열이고 API 는 배열이므로 daysCsv ↔ days 로 변환한다.
 * itineraries(priority 순) 와 alarmTime 은 RoutineService 가 채운다.
 */
public class Routine {
    private Long id;
    private Long userId;
    private String name;
    private String fromName;
    private Double fromLat;
    private Double fromLng;
    private String toName;
    private Double toLat;
    private Double toLng;
    private String boardTime;
    private Integer walkAdjustMin;
    private Integer notifyMin;
    private String daysCsv;
    private String widgetStartTime;
    private Boolean departAlarm;
    private Boolean boardingCheck;
    private Boolean failoverTransit;
    private Boolean alightAlarm;
    private Boolean showOnMap;
    private Boolean enabled;
    private OffsetDateTime createdAt;
    private OffsetDateTime updatedAt;

    // ---- 조인/계산 필드 ----
    private List<RoutineItinerary> itineraries;
    private String alarmTime;
    /** 오늘 출발 알림을 보낸 시각 (ISO, 아직 안 보냈으면 null). 앱이 열려 있으면 이 값을 보고 푸시와 별개로 화면에서 알림을 울린다 */
    private String departSentAt;
    /** 오늘 이 루틴의 탑승 구간에 걸린 이례상황 (목록·카드의 "이 루틴에 이례상황 있음" 표시용, RoutineService.decorate 가 채움) */
    private List<com.tdy.domain.incident.model.IncidentImpact> incidents;

    /** API 응답용 days 배열 */
    public List<String> getDays() {
        if (daysCsv == null || daysCsv.isBlank()) return List.of();
        return Arrays.stream(daysCsv.split(",")).map(String::trim).filter(s -> !s.isEmpty()).toList();
    }

    public void setDays(List<String> days) {
        this.daysCsv = days == null ? "" : String.join(",", days);
    }

    public boolean runsOn(String dayCode) {
        return getDays().contains(dayCode);
    }

    /** API 응답용 from/to 장소 객체 */
    public RoutinePlace getFrom() { return fromName == null ? null : new RoutinePlace(fromName, fromLat, fromLng); }
    public RoutinePlace getTo() { return toName == null ? null : new RoutinePlace(toName, toLat, toLng); }

    /** 선택 경로의 모든 노선 ID (중복 제거) — 이례상황·실시간 활성 등록용 */
    @JsonIgnore
    public List<String> getRouteIds() {
        List<String> ids = new java.util.ArrayList<>();
        for (RoutineItinerary it : getItineraries()) for (String id : it.allRouteIds()) if (!ids.contains(id)) ids.add(id);
        return ids;
    }

    @JsonIgnore
    public RoutineItinerary itineraryById(Long id) {
        if (id == null) return null;
        for (RoutineItinerary it : getItineraries()) if (id.equals(it.getId())) return it;
        return null;
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    @JsonIgnore
    public Long getUserId() { return userId; }
    public void setUserId(Long userId) { this.userId = userId; }
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    @JsonIgnore
    public String getFromName() { return fromName; }
    public void setFromName(String fromName) { this.fromName = fromName; }
    @JsonIgnore
    public Double getFromLat() { return fromLat; }
    public void setFromLat(Double fromLat) { this.fromLat = fromLat; }
    @JsonIgnore
    public Double getFromLng() { return fromLng; }
    public void setFromLng(Double fromLng) { this.fromLng = fromLng; }
    @JsonIgnore
    public String getToName() { return toName; }
    public void setToName(String toName) { this.toName = toName; }
    @JsonIgnore
    public Double getToLat() { return toLat; }
    public void setToLat(Double toLat) { this.toLat = toLat; }
    @JsonIgnore
    public Double getToLng() { return toLng; }
    public void setToLng(Double toLng) { this.toLng = toLng; }
    public String getBoardTime() { return boardTime; }
    public void setBoardTime(String boardTime) { this.boardTime = boardTime; }
    public Integer getWalkAdjustMin() { return walkAdjustMin == null ? 0 : walkAdjustMin; }
    public void setWalkAdjustMin(Integer walkAdjustMin) { this.walkAdjustMin = walkAdjustMin; }
    public Integer getNotifyMin() { return notifyMin; }
    public void setNotifyMin(Integer notifyMin) { this.notifyMin = notifyMin; }
    @JsonIgnore
    public String getDaysCsv() { return daysCsv; }
    public void setDaysCsv(String daysCsv) { this.daysCsv = daysCsv; }
    public String getWidgetStartTime() { return widgetStartTime; }
    public void setWidgetStartTime(String widgetStartTime) { this.widgetStartTime = widgetStartTime; }
    public Boolean getDepartAlarm() { return departAlarm; }
    public void setDepartAlarm(Boolean departAlarm) { this.departAlarm = departAlarm; }
    public Boolean getBoardingCheck() { return boardingCheck; }
    public void setBoardingCheck(Boolean boardingCheck) { this.boardingCheck = boardingCheck; }
    public Boolean getFailoverTransit() { return failoverTransit; }
    public void setFailoverTransit(Boolean failoverTransit) { this.failoverTransit = failoverTransit; }
    public Boolean getAlightAlarm() { return alightAlarm; }
    public void setAlightAlarm(Boolean alightAlarm) { this.alightAlarm = alightAlarm; }
    public Boolean getShowOnMap() { return showOnMap == null || showOnMap; }
    public void setShowOnMap(Boolean showOnMap) { this.showOnMap = showOnMap; }
    public Boolean getEnabled() { return enabled; }
    public void setEnabled(Boolean enabled) { this.enabled = enabled; }
    @JsonIgnore
    public OffsetDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(OffsetDateTime createdAt) { this.createdAt = createdAt; }
    @JsonIgnore
    public OffsetDateTime getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(OffsetDateTime updatedAt) { this.updatedAt = updatedAt; }
    public List<RoutineItinerary> getItineraries() { return itineraries == null ? List.of() : itineraries; }
    public void setItineraries(List<RoutineItinerary> itineraries) { this.itineraries = itineraries; }
    public String getAlarmTime() { return alarmTime; }
    public void setAlarmTime(String alarmTime) { this.alarmTime = alarmTime; }
    public String getDepartSentAt() { return departSentAt; }
    public void setDepartSentAt(String departSentAt) { this.departSentAt = departSentAt; }
    public List<com.tdy.domain.incident.model.IncidentImpact> getIncidents() { return incidents == null ? List.of() : incidents; }
    public void setIncidents(List<com.tdy.domain.incident.model.IncidentImpact> incidents) { this.incidents = incidents; }
}
