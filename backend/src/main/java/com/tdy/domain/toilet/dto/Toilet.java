package com.tdy.domain.toilet.dto;

import com.fasterxml.jackson.annotation.JsonInclude;

/**
 * toilets 테이블 한 행 = API 의 Toilet (API.md §3-1). 정류장 300m 안의 공중·개방화장실.
 * - distanceM: 좌표 검색일 때 채워진다
 */
public class Toilet {
    private Long id;
    private String name;
    private String kind;
    private String region;
    private String address;
    private String openHours;
    private Double lat;
    private Double lng;
    private Integer distanceM;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public String getKind() { return kind; }
    public void setKind(String kind) { this.kind = kind; }
    public String getRegion() { return region; }
    public void setRegion(String region) { this.region = region; }
    public String getAddress() { return address; }
    public void setAddress(String address) { this.address = address; }
    public String getOpenHours() { return openHours; }
    public void setOpenHours(String openHours) { this.openHours = openHours; }
    public Double getLat() { return lat; }
    public void setLat(Double lat) { this.lat = lat; }
    public Double getLng() { return lng; }
    public void setLng(Double lng) { this.lng = lng; }
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public Integer getDistanceM() { return distanceM; }
    public void setDistanceM(Integer distanceM) { this.distanceM = distanceM; }
}
