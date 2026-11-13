package com.tdy.domain.bus.dto;

import java.time.OffsetDateTime;

/**
 * bus_snapshots 테이블 한 행 (예측 학습용 이력). RealtimePollingJob 이 폴링마다 저장한다.
 */
public class BusSnapshot {
    private String routeId;
    private String vehicleId;
    private Integer stopSeq;
    private String stopId;
    private Integer remainSeat;
    private String congestion;
    private Double lat;
    private Double lng;
    private OffsetDateTime collectedAt;

    public static BusSnapshot of(String routeId, Bus b, OffsetDateTime at) {
        BusSnapshot s = new BusSnapshot();
        s.routeId = routeId;
        s.vehicleId = b.vehicleId();
        s.stopSeq = b.stopSeq();
        s.stopId = b.stopId();
        s.remainSeat = b.remainSeat();
        s.congestion = b.congestion();
        s.lat = b.lat();
        s.lng = b.lng();
        s.collectedAt = at;
        return s;
    }

    public String getRouteId() { return routeId; }
    public void setRouteId(String routeId) { this.routeId = routeId; }
    public String getVehicleId() { return vehicleId; }
    public void setVehicleId(String vehicleId) { this.vehicleId = vehicleId; }
    public Integer getStopSeq() { return stopSeq; }
    public void setStopSeq(Integer stopSeq) { this.stopSeq = stopSeq; }
    public String getStopId() { return stopId; }
    public void setStopId(String stopId) { this.stopId = stopId; }
    public Integer getRemainSeat() { return remainSeat; }
    public void setRemainSeat(Integer remainSeat) { this.remainSeat = remainSeat; }
    public String getCongestion() { return congestion; }
    public void setCongestion(String congestion) { this.congestion = congestion; }
    public Double getLat() { return lat; }
    public void setLat(Double lat) { this.lat = lat; }
    public Double getLng() { return lng; }
    public void setLng(Double lng) { this.lng = lng; }
    public OffsetDateTime getCollectedAt() { return collectedAt; }
    public void setCollectedAt(OffsetDateTime collectedAt) { this.collectedAt = collectedAt; }
}
