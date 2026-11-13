package com.tdy.domain.route.dto;

/**
 * 노선의 정류장 한 건 (route_stops JOIN stops) = API 의 RouteStop (API.md §2). FR-03.
 */
public class RouteStop {
    private String stopId;
    private Integer seq;
    private String name;
    private String stopNumber;
    private Double lat;
    private Double lng;
    private String direction;
    private Integer distM;   // 기점부터 누적거리(m), 없으면 null

    public String getStopId() { return stopId; }
    public void setStopId(String stopId) { this.stopId = stopId; }
    public Integer getSeq() { return seq; }
    public void setSeq(Integer seq) { this.seq = seq; }
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public String getStopNumber() { return stopNumber; }
    public void setStopNumber(String stopNumber) { this.stopNumber = stopNumber; }
    public Double getLat() { return lat; }
    public void setLat(Double lat) { this.lat = lat; }
    public Double getLng() { return lng; }
    public void setLng(Double lng) { this.lng = lng; }
    public Integer getDistM() { return distM; }
    public void setDistM(Integer distM) { this.distM = distM; }
    public String getDirection() { return direction; }
    public void setDirection(String direction) { this.direction = direction; }
}
