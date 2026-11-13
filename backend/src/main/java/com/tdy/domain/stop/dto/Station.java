package com.tdy.domain.stop.dto;

import java.time.OffsetDateTime;

import com.fasterxml.jackson.annotation.JsonIgnore;

/**
 * stations 테이블 한 행 = API 의 Station (API.md §2). EI-10. lineColor 는 호선 배지 색 (#RRGGBB).
 */
public class Station {
    private String stationId;
    private String name;
    private String line;
    private String lineColor;
    private Double lat;
    private Double lng;
    private OffsetDateTime syncedAt;

    public String getStationId() { return stationId; }
    public void setStationId(String stationId) { this.stationId = stationId; }
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public String getLine() { return line; }
    public void setLine(String line) { this.line = line; }
    public String getLineColor() { return lineColor; }
    public void setLineColor(String lineColor) { this.lineColor = lineColor; }
    public Double getLat() { return lat; }
    public void setLat(Double lat) { this.lat = lat; }
    public Double getLng() { return lng; }
    public void setLng(Double lng) { this.lng = lng; }
    @JsonIgnore
    public OffsetDateTime getSyncedAt() { return syncedAt; }
    public void setSyncedAt(OffsetDateTime syncedAt) { this.syncedAt = syncedAt; }

    protected void copyFrom(Station s) {
        setStationId(s.getStationId());
        setName(s.getName());
        setLine(s.getLine());
        setLineColor(s.getLineColor());
        setLat(s.getLat());
        setLng(s.getLng());
        setSyncedAt(s.getSyncedAt());
    }

    /** 호선명 → 기본 배지 색 (DB 에 line_color 가 없을 때 보완) */
    public static String defaultColor(String line) {
        if (line == null) return "#5A6B86";
        return switch (line) {
            case "1호선" -> "#0052A4"; case "2호선" -> "#00A84D"; case "3호선" -> "#EF7C1C"; case "4호선" -> "#00A5DE";
            case "5호선" -> "#996CAC"; case "6호선" -> "#CD7C2F"; case "7호선" -> "#747F00"; case "8호선" -> "#E6186C";
            case "9호선" -> "#BDB092"; case "김포골드라인" -> "#A17800"; case "공항철도" -> "#0090D2";
            case "경의중앙선" -> "#77C4A3"; case "신분당선" -> "#D4003B"; default -> "#5A6B86";
        };
    }
}
