package com.tdy.domain.routine.dto;

import java.util.List;
import java.util.Map;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.tdy.domain.transit.dto.Itinerary;
import com.tdy.domain.transit.dto.Leg;
import com.tdy.domain.transit.dto.LegRoute;

/**
 * routine_itineraries 한 행 = 루틴에 선택한 경로 하나 (API.md §9 RoutineItinerary).
 * itinerary 는 등록 시점의 카카오 경로 스냅샷(구간·형상·매칭 노선), selectedRouteIds 는 구간 인덱스별로 사용자가 고른 노선 ID.
 * 매퍼는 itineraryJson/selectedJson(문자열) 로 읽고 쓰며, RoutineService 가 객체 ↔ JSON 변환을 맡는다.
 */
public class RoutineItinerary {
    private Long id;
    private Long routineId;
    private Integer priority;
    private String firstMode;
    private String summary;
    private Integer totalMin;
    private Integer transfers;
    private Integer fare;
    private Integer walkToFirstMin;
    private Integer walkFromLastMin;
    private String firstStopId;
    private String lastStopId;
    private Double lastLat;
    private Double lastLng;
    private String itineraryJson;
    private String selectedJson;

    // ---- 객체 형태 (서비스가 채움) ----
    private Itinerary itinerary;
    private Integer delayMin; // 응답 전용: 오늘 이례상황 때문에 더 걸리는 시간(분). RoutineService 가 채운다 (저장하지 않음)
    private Map<String, List<String>> selectedRouteIds;

    /** 첫 대중교통 구간 (없으면 null) */
    @JsonIgnore
    public Leg firstTransitLeg() {
        return itinerary == null ? null : itinerary.firstTransitLeg();
    }

    /** 첫 대중교통 구간의 인덱스 (legs 기준). 없으면 -1 */
    @JsonIgnore
    public int firstTransitIdx() {
        if (itinerary == null) return -1;
        for (int i = 0; i < itinerary.legs().size(); i++) if (itinerary.legs().get(i).isTransit()) return i;
        return -1;
    }

    /**
     * 구간 legIdx 에서 "탈 수 있는 노선" = 사용자가 고른 노선 (매칭된 것만). 고른 게 없으면 매칭된 노선 전부.
     */
    @JsonIgnore
    public List<LegRoute> usableRoutes(int legIdx) {
        if (itinerary == null || legIdx < 0 || legIdx >= itinerary.legs().size()) return List.of();
        Leg leg = itinerary.legs().get(legIdx);
        List<String> chosen = selectedRouteIds == null ? null : selectedRouteIds.get(String.valueOf(legIdx));
        List<LegRoute> matched = leg.routes().stream().filter(LegRoute::isMatched).toList();
        if (chosen == null || chosen.isEmpty()) return matched;
        List<LegRoute> out = matched.stream().filter(r -> chosen.contains(r.routeId())).toList();
        return out.isEmpty() ? matched : out;
    }

    /** 경로의 모든 BUS 구간에서 쓸 노선 ID (이례상황·활성 등록용) */
    @JsonIgnore
    public List<String> allRouteIds() {
        if (itinerary == null) return List.of();
        List<String> ids = new java.util.ArrayList<>();
        for (int i = 0; i < itinerary.legs().size(); i++) {
            if (!itinerary.legs().get(i).isBus()) continue;
            for (LegRoute r : usableRoutes(i)) if (!ids.contains(r.routeId())) ids.add(r.routeId());
        }
        return ids;
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    @JsonIgnore
    public Long getRoutineId() { return routineId; }
    public void setRoutineId(Long routineId) { this.routineId = routineId; }
    public Integer getPriority() { return priority; }
    public void setPriority(Integer priority) { this.priority = priority; }
    public String getFirstMode() { return firstMode; }
    public void setFirstMode(String firstMode) { this.firstMode = firstMode; }
    public Integer getDelayMin() { return delayMin; }
    public void setDelayMin(Integer delayMin) { this.delayMin = delayMin; }
    public String getSummary() { return summary; }
    public void setSummary(String summary) { this.summary = summary; }
    public Integer getTotalMin() { return totalMin; }
    public void setTotalMin(Integer totalMin) { this.totalMin = totalMin; }
    public Integer getTransfers() { return transfers; }
    public void setTransfers(Integer transfers) { this.transfers = transfers; }
    public Integer getFare() { return fare; }
    public void setFare(Integer fare) { this.fare = fare; }
    public Integer getWalkToFirstMin() { return walkToFirstMin; }
    public void setWalkToFirstMin(Integer walkToFirstMin) { this.walkToFirstMin = walkToFirstMin; }
    public Integer getWalkFromLastMin() { return walkFromLastMin; }
    public void setWalkFromLastMin(Integer walkFromLastMin) { this.walkFromLastMin = walkFromLastMin; }
    public String getFirstStopId() { return firstStopId; }
    public void setFirstStopId(String firstStopId) { this.firstStopId = firstStopId; }
    public String getLastStopId() { return lastStopId; }
    public void setLastStopId(String lastStopId) { this.lastStopId = lastStopId; }
    public Double getLastLat() { return lastLat; }
    public void setLastLat(Double lastLat) { this.lastLat = lastLat; }
    public Double getLastLng() { return lastLng; }
    public void setLastLng(Double lastLng) { this.lastLng = lastLng; }
    @JsonIgnore
    public String getItineraryJson() { return itineraryJson; }
    public void setItineraryJson(String itineraryJson) { this.itineraryJson = itineraryJson; }
    @JsonIgnore
    public String getSelectedJson() { return selectedJson; }
    public void setSelectedJson(String selectedJson) { this.selectedJson = selectedJson; }
    public Itinerary getItinerary() { return itinerary; }
    public void setItinerary(Itinerary itinerary) { this.itinerary = itinerary; }
    public Map<String, List<String>> getSelectedRouteIds() { return selectedRouteIds == null ? Map.of() : selectedRouteIds; }
    public void setSelectedRouteIds(Map<String, List<String>> selectedRouteIds) { this.selectedRouteIds = selectedRouteIds; }
}
