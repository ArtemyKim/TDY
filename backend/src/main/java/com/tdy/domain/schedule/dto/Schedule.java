package com.tdy.domain.schedule.dto;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.databind.JsonNode;

/**
 * schedules 한 행 = 스케줄러 일정 (API.md §9-1). 요청·응답 모양은 프론트 stores/schedule.js 의 Schedule 과 같다.
 * from/to/itinerary 는 화면이 보낸 JSON 그대로 저장한다 — 매퍼는 *Json 문자열, API 는 JsonNode (ScheduleService 가 변환).
 */
public class Schedule {
    private Long id;
    private Long userId;
    private String title;
    private String color;
    private Boolean on;
    private String date;      // YYYY-MM-DD
    private String time;      // HH:mm 출발 시각
    private String fromJson;
    private String toJson;
    private String itineraryJson;
    private String source;    // 경로 출처 KAKAO | TMAP | MOCK
    private Integer pre;      // (더 쓰지 않음) 예전 미리 알림(분) — 출발 알림과 겹쳐 없앴다. 칼럼·필드만 남아 있다
    private Integer lead;     // 출발 알림을 나갈 시각보다 n분 먼저
    private String src;       // 직접 | google | kakao (어디서 온 일정인지)
    private String gcalId;    // 구글 캘린더 일정 id
    private String gcalLoc;   // 가져온 캘린더의 장소 원문
    private String kcalId;    // 카카오 톡캘린더 일정 id
    private String createdAt;
    private String preSentAt;  // (더 쓰지 않음) 예전 미리 알림을 보낸 시각
    private Integer delayMin;  // 응답 전용: 오늘 일정이면 이례상황 때문에 더 걸리는 시간(분). ScheduleService 가 채운다 (저장하지 않음)
    private String leadSentAt; // 출발 알림을 보낸 시각 (ISO, 아직이면 null) — 앱이 열려 있으면 이 값을 보고 화면에서 울린다

    // ---- API 전용 (JSON 객체) ----
    private JsonNode from;
    private JsonNode to;
    private JsonNode itinerary;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    @JsonIgnore
    public Long getUserId() { return userId; }
    @JsonIgnore
    public void setUserId(Long userId) { this.userId = userId; }
    public String getTitle() { return title; }
    public void setTitle(String title) { this.title = title; }
    public String getColor() { return color; }
    public void setColor(String color) { this.color = color; }
    public Boolean getOn() { return on; }
    public void setOn(Boolean on) { this.on = on; }
    public String getDate() { return date; }
    public void setDate(String date) { this.date = date; }
    public String getTime() { return time; }
    public void setTime(String time) { this.time = time; }
    @JsonIgnore
    public String getFromJson() { return fromJson; }
    @JsonIgnore
    public void setFromJson(String fromJson) { this.fromJson = fromJson; }
    @JsonIgnore
    public String getToJson() { return toJson; }
    @JsonIgnore
    public void setToJson(String toJson) { this.toJson = toJson; }
    @JsonIgnore
    public String getItineraryJson() { return itineraryJson; }
    @JsonIgnore
    public void setItineraryJson(String itineraryJson) { this.itineraryJson = itineraryJson; }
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
    public String getGcalLoc() { return gcalLoc; }
    public void setGcalLoc(String gcalLoc) { this.gcalLoc = gcalLoc; }
    public String getKcalId() { return kcalId; }
    public void setKcalId(String kcalId) { this.kcalId = kcalId; }
    @JsonProperty(access = JsonProperty.Access.READ_ONLY)
    public String getCreatedAt() { return createdAt; }
    public void setCreatedAt(String createdAt) { this.createdAt = createdAt; }
    @JsonProperty(access = JsonProperty.Access.READ_ONLY)
    public String getPreSentAt() { return preSentAt; }
    public void setPreSentAt(String preSentAt) { this.preSentAt = preSentAt; }
    @JsonProperty(access = JsonProperty.Access.READ_ONLY)
    public String getLeadSentAt() { return leadSentAt; }
    public void setLeadSentAt(String leadSentAt) { this.leadSentAt = leadSentAt; }
    @JsonProperty(access = JsonProperty.Access.READ_ONLY)
    public Integer getDelayMin() { return delayMin; }
    public void setDelayMin(Integer delayMin) { this.delayMin = delayMin; }
    public JsonNode getFrom() { return from; }
    public void setFrom(JsonNode from) { this.from = from; }
    public JsonNode getTo() { return to; }
    public void setTo(JsonNode to) { this.to = to; }
    public JsonNode getItinerary() { return itinerary; }
    public void setItinerary(JsonNode itinerary) { this.itinerary = itinerary; }
}
