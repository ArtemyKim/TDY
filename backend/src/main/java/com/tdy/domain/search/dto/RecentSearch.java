package com.tdy.domain.search.dto;

import java.time.OffsetDateTime;

import com.fasterxml.jackson.annotation.JsonIgnore;

/** recent_searches 한 행 = API 의 RecentSearch (API.md §2). FR-10. targetType = ROUTE | STOP | STATION | PLACE */
public class RecentSearch {
    private Long id;
    private Long userId;
    private String targetType;
    private String targetId;
    private String name;
    private String sub;
    private Double lat;
    private Double lng;
    private OffsetDateTime searchedAt;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    @JsonIgnore
    public Long getUserId() { return userId; }
    public void setUserId(Long userId) { this.userId = userId; }
    public String getTargetType() { return targetType; }
    public void setTargetType(String targetType) { this.targetType = targetType; }
    public String getTargetId() { return targetId; }
    public void setTargetId(String targetId) { this.targetId = targetId; }
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public String getSub() { return sub; }
    public void setSub(String sub) { this.sub = sub; }
    public Double getLat() { return lat; }
    public void setLat(Double lat) { this.lat = lat; }
    public Double getLng() { return lng; }
    public void setLng(Double lng) { this.lng = lng; }
    public OffsetDateTime getSearchedAt() { return searchedAt; }
    public void setSearchedAt(OffsetDateTime searchedAt) { this.searchedAt = searchedAt; }
}
