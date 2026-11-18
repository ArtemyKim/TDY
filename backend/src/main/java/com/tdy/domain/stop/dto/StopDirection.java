package com.tdy.domain.stop.dto;

/**
 * (정류장 ID, 방면) 한 쌍 — Stop.direction 을 한 번의 쿼리로 채우기 위한 행.
 * 방면은 그 정류장을 지나는 노선들의 "다음 정류장" 중 가장 많이 나오는 이름이다 (StopMapper.findDirectionsByStops).
 */
public class StopDirection {
    private String stopId;
    private String direction;
    public String getStopId() { return stopId; }
    public void setStopId(String stopId) { this.stopId = stopId; }
    public String getDirection() { return direction; }
    public void setDirection(String direction) { this.direction = direction; }
}
