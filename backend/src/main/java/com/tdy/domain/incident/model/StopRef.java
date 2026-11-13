package com.tdy.domain.incident.model;

/** 영향 구간의 양 끝 정류장 { stopId, name, seq } (API.md §8 IncidentImpact.fromStop/toStop) */
public class StopRef {
    private String stopId;
    private String name;
    private Integer seq;

    public StopRef() {}
    public StopRef(String stopId, String name, Integer seq) { this.stopId = stopId; this.name = name; this.seq = seq; }

    public String getStopId() { return stopId; }
    public void setStopId(String stopId) { this.stopId = stopId; }
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public Integer getSeq() { return seq; }
    public void setSeq(Integer seq) { this.seq = seq; }
}
