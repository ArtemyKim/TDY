package com.tdy.domain.route.dto;

/**
 * route_paths 테이블 한 행 (배치 upsert 용).
 */
public class RoutePathRow {
    private String routeId;
    private Integer seq;
    private Double lat;
    private Double lng;

    public RoutePathRow() {}
    public RoutePathRow(String routeId, Integer seq, Double lat, Double lng) {
        this.routeId = routeId; this.seq = seq; this.lat = lat; this.lng = lng;
    }
    public String getRouteId() { return routeId; }
    public void setRouteId(String routeId) { this.routeId = routeId; }
    public Integer getSeq() { return seq; }
    public void setSeq(Integer seq) { this.seq = seq; }
    public Double getLat() { return lat; }
    public void setLat(Double lat) { this.lat = lat; }
    public Double getLng() { return lng; }
    public void setLng(Double lng) { this.lng = lng; }
}
