package com.tdy.domain.route.dto;

import java.time.OffsetDateTime;

import com.fasterxml.jackson.annotation.JsonIgnore;

/**
 * routes 테이블 한 행 = API 의 Route (API.md §2). FR-02, FR-03.
 * typeGroup 은 type 에서 파생: 광역직행·광역좌석·광역급행·광역·공항·시외(·직행) → EXPRESS(좌석 제공), 그 외 → LOCAL(혼잡도만).
 */
public class Route {
    /** 좌석 정보가 제공되는 유형 키워드 (API.md §2 typeGroup 규칙) */
    private static final String[] EXPRESS_KEYWORDS = { "광역", "급행", "공항", "시외", "직행" };

    /** type 문자열 → "EXPRESS" | "LOCAL" */
    public static String typeGroupOf(String type) {
        if (type == null) return "LOCAL";
        for (String k : EXPRESS_KEYWORDS) if (type.contains(k)) return "EXPRESS";
        return "LOCAL";
    }

    private String routeId;
    private String number;
    private String region;      // GG | SEOUL
    private String type;        // 광역직행 | 간선 | ...
    private String origin;
    private String destination;
    private Boolean isExpress;
    private Integer headwayMin;
    private String firstBus;
    private String lastBus;
    private OffsetDateTime syncedAt;

    public String getRouteId() { return routeId; }
    public void setRouteId(String routeId) { this.routeId = routeId; }
    public String getNumber() { return number; }
    public void setNumber(String number) { this.number = number; }
    public String getRegion() { return region; }
    public void setRegion(String region) { this.region = region; }
    public String getType() { return type; }
    public void setType(String type) { this.type = type; }
    public String getOrigin() { return origin; }
    public void setOrigin(String origin) { this.origin = origin; }
    public String getDestination() { return destination; }
    public void setDestination(String destination) { this.destination = destination; }
    /** JSON 필드명을 isExpress 로 유지하기 위해 getter 이름을 이렇게 둔다 */
    public Boolean getIsExpress() { return isExpress; }
    public void setIsExpress(Boolean isExpress) { this.isExpress = isExpress; }
    /** 파생 필드 — JSON 에 typeGroup 으로 나간다 */
    public String getTypeGroup() { return typeGroupOf(type); }
    @JsonIgnore
    public boolean isExpressGroup() { return "EXPRESS".equals(getTypeGroup()); }
    public Integer getHeadwayMin() { return headwayMin; }
    public void setHeadwayMin(Integer headwayMin) { this.headwayMin = headwayMin; }
    public String getFirstBus() { return firstBus; }
    public void setFirstBus(String firstBus) { this.firstBus = firstBus; }
    public String getLastBus() { return lastBus; }
    public void setLastBus(String lastBus) { this.lastBus = lastBus; }
    @JsonIgnore
    public OffsetDateTime getSyncedAt() { return syncedAt; }
    public void setSyncedAt(OffsetDateTime syncedAt) { this.syncedAt = syncedAt; }
}
