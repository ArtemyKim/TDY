package com.tdy.domain.incident.model;

import java.time.OffsetDateTime;
import java.util.List;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.tdy.global.common.TimeUtil;

/**
 * incidents 테이블 한 행 = API 의 Incident (API.md §8, FR-11).
 * - kind: PROTEST | ACCIDENT | CONSTRUCTION | EVENT | CONTROL (kindLabel 파생)
 * - source: SPATIC | TOPIS | ITS | MANUAL (sourceLabel 파생), (source, sourceRef) 로 중복 수집 방지
 * - geometry: geom_type / geom_json / radius_m 컬럼을 합친 파생 객체
 * - march / controlLevel: 행진 여부 × 통제 수준 분류 (지금은 SPATIC 만 채운다 — SpaticProtestSource)
 * - startsAt/endsAt: DB 에서는 OffsetDateTime 으로 받고(setter), API 로는 ISO(+09:00) 문자열로 내보낸다(getter).
 *   MyBatis 는 조회 시 setter 타입을, 저장 시 getter 타입을 보므로 INSERT 에는 OffsetDateTime 을 돌려주는 getStartsAtTime/getEndsAtTime 을 쓴다.
 */
public class Incident {
    private Long id;
    private String kind;
    private String title;
    private String placeText;
    private OffsetDateTime startsAt;
    private OffsetDateTime endsAt;
    private String source;
    private String sourceRef;
    private String confidence;
    private String geomType;
    private String geomJson;
    private Integer radiusM;
    private String detourText;
    private boolean march;        // 행진·행사 코스처럼 움직이는 행렬인지
    private String controlLevel;  // 통제 수준 CONTROL_* — 분류 대상이 아닌 원천(TOPIS·도시데이터)은 null
    private OffsetDateTime createdAt;
    private List<String> affectedRouteIds;

    /** 통제 수준 (FR-11 지연 계산용): 통제 없음 | n차선 통제 | 전면통제 */
    public static final String CONTROL_NONE = "NONE", CONTROL_PARTIAL = "PARTIAL", CONTROL_FULL = "FULL";

    public static String kindLabelOf(String kind) {
        if (kind == null) return null;
        return switch (kind) {
            case "PROTEST" -> "집회"; case "ACCIDENT" -> "사고"; case "CONSTRUCTION" -> "공사";
            case "EVENT" -> "행사"; case "CONTROL" -> "통제"; case "CROWD" -> "인파"; default -> kind;
        };
    }

    public static String sourceLabelOf(String source) {
        if (source == null) return null;
        return switch (source) {
            case "SPATIC" -> "서울경찰청 교통정보센터 집회"; case "ITS" -> "ITS 돌발상황"; case "TOPIS" -> "서울시 실시간 돌발정보";
            case "CITYDATA" -> "서울시 실시간 도시데이터";
            case "MANUAL" -> "운영자 입력"; default -> source;
        };
    }

    /** 지금 시각 기준 진행 중인지 */
    public boolean isActiveAt(OffsetDateTime t) {
        return startsAt != null && endsAt != null && !t.isBefore(startsAt) && !t.isAfter(endsAt);
    }

    // ---- 파생 (JSON 전용) ----
    public String getKindLabel() { return kindLabelOf(kind); }
    public String getSourceLabel() { return sourceLabelOf(source); }
    public Geometry getGeometry() { return new Geometry(geomType, Geometry.parsePoints(geomJson), radiusM); }
    /**
     * 영향 범위 폴리곤 (API 전용 파생): LINE 은 반경만큼 양쪽으로 띄우고 꼭짓점·양 끝을 둥글게 이은 버퍼(GIS buffer),
     * POLYGON 은 그대로, POINT 는 null (프론트가 원으로 그림). 지도에 "원을 여러 개 붙인 매끄러운 범위" 로 보인다.
     */
    public List<com.tdy.domain.route.dto.PathPoint> getBuffer() {
        Geometry g = getGeometry();
        if ("LINE".equals(g.getType()) && g.getRadiusM() != null && g.getPoints().size() >= 2) {
            return com.tdy.global.common.GeoUtil.bufferLine(g.getPoints(), g.getRadiusM());
        }
        if ("POLYGON".equals(g.getType())) return g.getPoints();
        return null;
    }
    public void setGeometry(Geometry g) {
        this.geomType = g.getType();
        this.geomJson = g.toJson();
        this.radiusM = g.getRadiusM();
    }
    public List<String> getAffectedRouteIds() { return affectedRouteIds == null ? List.of() : affectedRouteIds; }
    public void setAffectedRouteIds(List<String> ids) { this.affectedRouteIds = ids; }

    public String getStartsAt() { return TimeUtil.iso(startsAt); }
    public void setStartsAt(OffsetDateTime startsAt) { this.startsAt = startsAt; }
    public String getEndsAt() { return TimeUtil.iso(endsAt); }
    public void setEndsAt(OffsetDateTime endsAt) { this.endsAt = endsAt; }
    @JsonIgnore public OffsetDateTime startsAtTime() { return startsAt; }
    @JsonIgnore public OffsetDateTime endsAtTime() { return endsAt; }
    /** MyBatis INSERT 용 (#{startsAtTime}): getStartsAt() 은 API 용 문자열이라 TIMESTAMPTZ 컬럼에 그대로 넣으면 타입 오류가 난다 */
    @JsonIgnore public OffsetDateTime getStartsAtTime() { return startsAt; }
    @JsonIgnore public OffsetDateTime getEndsAtTime() { return endsAt; }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public String getKind() { return kind; }
    public void setKind(String kind) { this.kind = kind; }
    public String getTitle() { return title; }
    public void setTitle(String title) { this.title = title; }
    public String getPlaceText() { return placeText; }
    public void setPlaceText(String placeText) { this.placeText = placeText; }
    public String getSource() { return source; }
    public void setSource(String source) { this.source = source; }
    @JsonIgnore
    public String getSourceRef() { return sourceRef; }
    public void setSourceRef(String sourceRef) { this.sourceRef = sourceRef; }
    public String getConfidence() { return confidence; }
    public void setConfidence(String confidence) { this.confidence = confidence; }
    @JsonIgnore
    public String getGeomType() { return geomType; }
    public void setGeomType(String geomType) { this.geomType = geomType; }
    @JsonIgnore
    public String getGeomJson() { return geomJson; }
    public void setGeomJson(String geomJson) { this.geomJson = geomJson; }
    @JsonIgnore
    public Integer getRadiusM() { return radiusM; }
    public void setRadiusM(Integer radiusM) { this.radiusM = radiusM; }
    public String getDetourText() { return detourText; }
    public void setDetourText(String detourText) { this.detourText = detourText; }
    public boolean isMarch() { return march; }
    public void setMarch(boolean march) { this.march = march; }
    public String getControlLevel() { return controlLevel; }
    public void setControlLevel(String controlLevel) { this.controlLevel = controlLevel; }
    @JsonIgnore
    public OffsetDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(OffsetDateTime createdAt) { this.createdAt = createdAt; }
}
