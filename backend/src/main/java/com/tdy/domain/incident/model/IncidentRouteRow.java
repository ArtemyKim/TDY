package com.tdy.domain.incident.model;

/** incident_routes 한 행 (IncidentImpactService 가 계산해 저장) */
public class IncidentRouteRow {
    private Long incidentId;
    private String routeId;
    private Integer fromSeq;
    private Integer toSeq;

    public IncidentRouteRow() {}
    public IncidentRouteRow(Long incidentId, String routeId, Integer fromSeq, Integer toSeq) {
        this.incidentId = incidentId; this.routeId = routeId; this.fromSeq = fromSeq; this.toSeq = toSeq;
    }
    public Long getIncidentId() { return incidentId; }
    public void setIncidentId(Long incidentId) { this.incidentId = incidentId; }
    public String getRouteId() { return routeId; }
    public void setRouteId(String routeId) { this.routeId = routeId; }
    public Integer getFromSeq() { return fromSeq; }
    public void setFromSeq(Integer fromSeq) { this.fromSeq = fromSeq; }
    public Integer getToSeq() { return toSeq; }
    public void setToSeq(Integer toSeq) { this.toSeq = toSeq; }
}
