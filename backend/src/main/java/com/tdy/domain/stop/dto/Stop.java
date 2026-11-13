package com.tdy.domain.stop.dto;

import java.time.OffsetDateTime;
import java.util.List;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonInclude;

/**
 * stops 테이블 한 행 = API 의 Stop (API.md §2).
 * - distanceM: 좌표 검색일 때만 채워진다
 * - direction: 노선 문맥(노선의 정류장 목록)에서만 채워진다
 * - routeNumbers: 이 정류장을 지나는 노선 번호 미리보기 (최대 6개, StopService 가 채움)
 */
public class Stop {
    private String stopId;
    private String name;
    private String stopNumber;
    private String region;
    private Double lat;
    private Double lng;
    private String direction;
    private Integer distanceM;
    private List<String> routeNumbers;
    private OffsetDateTime syncedAt;

    public String getStopId() { return stopId; }
    public void setStopId(String stopId) { this.stopId = stopId; }
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public String getStopNumber() { return stopNumber; }
    public void setStopNumber(String stopNumber) { this.stopNumber = stopNumber; }
    public String getRegion() { return region; }
    public void setRegion(String region) { this.region = region; }
    public Double getLat() { return lat; }
    public void setLat(Double lat) { this.lat = lat; }
    public Double getLng() { return lng; }
    public void setLng(Double lng) { this.lng = lng; }
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public String getDirection() { return direction; }
    public void setDirection(String direction) { this.direction = direction; }
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public Integer getDistanceM() { return distanceM; }
    public void setDistanceM(Integer distanceM) { this.distanceM = distanceM; }
    public List<String> getRouteNumbers() { return routeNumbers == null ? List.of() : routeNumbers; }
    public void setRouteNumbers(List<String> routeNumbers) { this.routeNumbers = routeNumbers; }
    @JsonIgnore
    public OffsetDateTime getSyncedAt() { return syncedAt; }
    public void setSyncedAt(OffsetDateTime syncedAt) { this.syncedAt = syncedAt; }

    /** 다른 Stop 의 기본 필드를 복사 (StopDetail 등 파생 객체 생성용) */
    protected void copyFrom(Stop s) {
        setStopId(s.getStopId());
        setName(s.getName());
        setStopNumber(s.getStopNumber());
        setRegion(s.getRegion());
        setLat(s.getLat());
        setLng(s.getLng());
        setDirection(s.getDirection());
        setDistanceM(s.getDistanceM());
        setRouteNumbers(s.getRouteNumbers());
        setSyncedAt(s.getSyncedAt());
    }
}
