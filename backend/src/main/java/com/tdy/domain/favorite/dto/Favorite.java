package com.tdy.domain.favorite.dto;

import com.fasterxml.jackson.annotation.JsonIgnore;

/**
 * favorites 한 행 (API.md §11 Favorite, FR-09). targetType = STOP | ROUTE | PLACE.
 * PLACE 는 targetId 없이 name/address/lat/lng 로 저장한다. POST /favorites 의 응답으로도 쓰인다.
 */
public class Favorite {
    private Long id;
    private Long userId;
    private String targetType;
    private String targetId;
    private String name;
    private String address;
    private Double lat;
    private Double lng;
    private Integer sortOrder;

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
    public String getAddress() { return address; }
    public void setAddress(String address) { this.address = address; }
    public Double getLat() { return lat; }
    public void setLat(Double lat) { this.lat = lat; }
    public Double getLng() { return lng; }
    public void setLng(Double lng) { this.lng = lng; }
    public Integer getSortOrder() { return sortOrder; }
    public void setSortOrder(Integer sortOrder) { this.sortOrder = sortOrder; }
}
