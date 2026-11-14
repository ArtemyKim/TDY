package com.tdy.domain.schedule.dto;

import java.time.LocalDate;
import java.time.OffsetDateTime;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.tdy.domain.transit.dto.Itinerary;

/**
 * 스케줄러 일정 (API.md §11-1) — 계정별로 서버에 저장한다.
 * JSON 키는 화면이 쓰던 이름 그대로 ( on / pre / lead / from / to / itinerary ), DB 컬럼은 ScheduleMapper.xml 의 resultMap 에서 맞춘다.
 */
public class Schedule {

    private Long id;
    @JsonIgnore
    private Long userId;
    private String title;
    private String color;
    private Boolean on;             // 출발 알림 받기 (컬럼 enabled)
    private LocalDate date;         // 컬럼 depart_date
    private String time;            // 컬럼 depart_time, HH:mm
    @JsonIgnore
    private String fromName;
    @JsonIgnore
    private Double fromLat;
    @JsonIgnore
    private Double fromLng;
    @JsonIgnore
    private String toName;
    @JsonIgnore
    private Double toLat;
    @JsonIgnore
    private Double toLng;
    /** DB 에 저장되는 경로 스냅샷 원문 — 응답에는 itinerary 로 나간다 */
    @JsonIgnore
    private String itineraryJson;
    private Itinerary itinerary;
    private String source;
    private Integer pre;            // 컬럼 pre_min
    private Integer lead;           // 컬럼 lead_min
    private String src;
    private String gcalId;
    private OffsetDateTime createdAt;

    /** 화면이 쓰는 모양: from/to 는 { name, lat, lng } */
    public SchedulePlace getFrom() { return fromName == null ? null : new SchedulePlace(fromName, fromLat, fromLng); }
    public SchedulePlace getTo() { return toName == null ? null : new SchedulePlace(toName, toLat, toLng); }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public Long getUserId() { return userId; }
    public void setUserId(Long userId) { this.userId = userId; }
    public String getTitle() { return title; }
    public void setTitle(String title) { this.title = title; }
    public String getColor() { return color; }
    public void setColor(String color) { this.color = color; }
    public Boolean getOn() { return on; }
    public void setOn(Boolean on) { this.on = on; }
    public LocalDate getDate() { return date; }
    public void setDate(LocalDate date) { this.date = date; }
    public String getTime() { return time; }
    public void setTime(String time) { this.time = time; }
    public String getFromName() { return fromName; }
    public void setFromName(String fromName) { this.fromName = fromName; }
    public Double getFromLat() { return fromLat; }
    public void setFromLat(Double fromLat) { this.fromLat = fromLat; }
    public Double getFromLng() { return fromLng; }
    public void setFromLng(Double fromLng) { this.fromLng = fromLng; }
    public String getToName() { return toName; }
    public void setToName(String toName) { this.toName = toName; }
    public Double getToLat() { return toLat; }
    public void setToLat(Double toLat) { this.toLat = toLat; }
    public Double getToLng() { return toLng; }
    public void setToLng(Double toLng) { this.toLng = toLng; }
    public String getItineraryJson() { return itineraryJson; }
    public void setItineraryJson(String itineraryJson) { this.itineraryJson = itineraryJson; }
    public Itinerary getItinerary() { return itinerary; }
    public void setItinerary(Itinerary itinerary) { this.itinerary = itinerary; }
    public String getSource() { return source; }
    public void setSource(String source) { this.source = source; }
    public Integer getPre() { return pre; }
    public void setPre(Integer pre) { this.pre = pre; }
    public Integer getLead() { return lead; }
    public void setLead(Integer lead) { this.lead = lead; }
    public String getSrc() { return src; }
    public void setSrc(String src) { this.src = src; }
    public String getGcalId() { return gcalId; }
    public void setGcalId(String gcalId) { this.gcalId = gcalId; }
    public OffsetDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(OffsetDateTime createdAt) { this.createdAt = createdAt; }
}
