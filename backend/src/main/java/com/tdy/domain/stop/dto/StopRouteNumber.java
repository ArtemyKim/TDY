package com.tdy.domain.stop.dto;

/** (정류장 ID, 노선 번호) 한 쌍 — Stop.routeNumbers 미리보기를 한 번의 쿼리로 채우기 위한 행 */
public class StopRouteNumber {
    private String stopId;
    private String number;
    public String getStopId() { return stopId; }
    public void setStopId(String stopId) { this.stopId = stopId; }
    public String getNumber() { return number; }
    public void setNumber(String number) { this.number = number; }
}
