package com.tdy.domain.route.dto;

/**
 * 노선 도로 형상의 점 하나 (route_paths). API 의 {lat,lng}.
 */
public class PathPoint {
    private Double lat;
    private Double lng;

    public PathPoint() {}
    public PathPoint(Double lat, Double lng) { this.lat = lat; this.lng = lng; }

    public Double getLat() { return lat; }
    public void setLat(Double lat) { this.lat = lat; }
    public Double getLng() { return lng; }
    public void setLng(Double lng) { this.lng = lng; }
}
