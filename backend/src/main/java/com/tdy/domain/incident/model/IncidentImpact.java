package com.tdy.domain.incident.model;

import java.time.OffsetDateTime;
import java.time.ZonedDateTime;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.tdy.global.common.TimeUtil;

/**
 * 이례상황이 특정 노선에 미치는 영향 = incident_routes 한 행 + 표시 정보 (API.md §8 IncidentImpact, FR-11).
 * 지연 시간은 제공하지 않는다 — 화면은 "이례상황 있음 · 지연/우회 가능" 수준으로만 안내한다.
 */
public class IncidentImpact {
    private Long incidentId;
    private String kind;
    private String title;
    private OffsetDateTime startsAt;
    private OffsetDateTime endsAt;
    private String routeId;
    private String number;
    private String type; // 노선 유형(routes.type: 광역직행·간선·지선…) — 화면이 번호 배지 색을 정하는 데 쓴다
    private StopRef fromStop;
    private StopRef toStop;
    private String detourText;
    private String controlLevel; // 그 이례상황의 통제 수준 (Incident.CONTROL_*, 분류 안 된 원천은 null) — 지연 계산용

    public String getKindLabel() { return Incident.kindLabelOf(kind); }
    public String getStartsAt() { return TimeUtil.iso(startsAt); }
    public void setStartsAt(OffsetDateTime t) { this.startsAt = t; }
    public String getEndsAt() { return TimeUtil.iso(endsAt); }
    public void setEndsAt(OffsetDateTime t) { this.endsAt = t; }

    /** 영향 구간이 [fromSeq, toSeq] 순번 범위와 겹치는지 (루틴 출발→도착 구간 판정) */
    @JsonIgnore
    public boolean overlaps(int fromSeq, int toSeq) {
        if (fromStop == null || toStop == null || fromStop.getSeq() == null || toStop.getSeq() == null) return true;
        int lo = Math.min(fromSeq, toSeq), hi = Math.max(fromSeq, toSeq);
        return fromStop.getSeq() <= hi && toStop.getSeq() >= lo;
    }

    /** 이례상황 시간이 [from, to] 와 겹치는지 (루틴 이동 시간대 판정). 시작·종료 시각을 모르면 보수적으로 겹친다고 본다 */
    @JsonIgnore
    public boolean overlapsTime(ZonedDateTime from, ZonedDateTime to) {
        if (startsAt == null || endsAt == null) return true;
        return !startsAt.toInstant().isAfter(to.toInstant()) && !endsAt.toInstant().isBefore(from.toInstant());
    }

    public Long getIncidentId() { return incidentId; }
    public void setIncidentId(Long incidentId) { this.incidentId = incidentId; }
    @JsonIgnore
    public String getKind() { return kind; }
    public void setKind(String kind) { this.kind = kind; }
    public String getTitle() { return title; }
    public void setTitle(String title) { this.title = title; }
    public String getRouteId() { return routeId; }
    public void setRouteId(String routeId) { this.routeId = routeId; }
    public String getNumber() { return number; }
    public void setNumber(String number) { this.number = number; }
    public String getType() { return type; }
    public void setType(String type) { this.type = type; }
    public StopRef getFromStop() { return fromStop; }
    public void setFromStop(StopRef fromStop) { this.fromStop = fromStop; }
    public StopRef getToStop() { return toStop; }
    public void setToStop(StopRef toStop) { this.toStop = toStop; }
    public String getDetourText() { return detourText; }
    public void setDetourText(String detourText) { this.detourText = detourText; }
    public String getControlLevel() { return controlLevel; }
    public void setControlLevel(String controlLevel) { this.controlLevel = controlLevel; }
}
