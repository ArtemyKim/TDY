package com.tdy.domain.route.dto;

/**
 * route_stops 테이블 한 행 (배치 upsert 용).
 */
public class RouteStopRow {
    private String routeId;
    private String stopId;
    private Integer seq;
    private String direction;

    public RouteStopRow() {}
    public RouteStopRow(String routeId, String stopId, Integer seq, String direction) {
        this.routeId = routeId; this.stopId = stopId; this.seq = seq; this.direction = direction;
    }
    public String getRouteId() { return routeId; }
    public void setRouteId(String routeId) { this.routeId = routeId; }
    public String getStopId() { return stopId; }
    public void setStopId(String stopId) { this.stopId = stopId; }
    public Integer getSeq() { return seq; }
    public void setSeq(Integer seq) { this.seq = seq; }
    public String getDirection() { return direction; }
    public void setDirection(String direction) { this.direction = direction; }
}
