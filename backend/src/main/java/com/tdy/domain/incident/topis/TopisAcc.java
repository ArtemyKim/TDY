package com.tdy.domain.incident.topis;

import java.time.OffsetDateTime;

/**
 * 서울시 실시간 돌발정보(TOPIS, 열린데이터광장 OA-13315 "AccInfo") 한 건 = topis_accidents 테이블 한 행.
 * 원본 값을 그대로 보관하고(tmX/tmY = EPSG:5181), 앱 표시용 위도·경도를 같이 저장한다.
 */
public class TopisAcc {
    private String accId;
    private String accType;      // A01 …  (대분류)
    private String accTypeNm;    // 교통사고 / 공사 / …
    private String accDtype;     // 01B01 … (세부)
    private String accDtypeNm;   // 추돌사고 …
    private OffsetDateTime occrAt;    // 발생 일시
    private OffsetDateTime expClrAt;  // 해제 예정 일시 (없을 수 있음)
    private String linkId;       // 서울시 표준링크 ID
    private String accRoadCode;
    private Double tmX;          // grs80tm_x (EPSG:5181, m)
    private Double tmY;
    private Double lat;
    private Double lng;
    private String accInfo;      // 돌발 내용 원문

    public String getAccId() { return accId; }
    public void setAccId(String v) { this.accId = v; }
    public String getAccType() { return accType; }
    public void setAccType(String v) { this.accType = v; }
    public String getAccTypeNm() { return accTypeNm; }
    public void setAccTypeNm(String v) { this.accTypeNm = v; }
    public String getAccDtype() { return accDtype; }
    public void setAccDtype(String v) { this.accDtype = v; }
    public String getAccDtypeNm() { return accDtypeNm; }
    public void setAccDtypeNm(String v) { this.accDtypeNm = v; }
    public OffsetDateTime getOccrAt() { return occrAt; }
    public void setOccrAt(OffsetDateTime v) { this.occrAt = v; }
    public OffsetDateTime getExpClrAt() { return expClrAt; }
    public void setExpClrAt(OffsetDateTime v) { this.expClrAt = v; }
    public String getLinkId() { return linkId; }
    public void setLinkId(String v) { this.linkId = v; }
    public String getAccRoadCode() { return accRoadCode; }
    public void setAccRoadCode(String v) { this.accRoadCode = v; }
    public Double getTmX() { return tmX; }
    public void setTmX(Double v) { this.tmX = v; }
    public Double getTmY() { return tmY; }
    public void setTmY(Double v) { this.tmY = v; }
    public Double getLat() { return lat; }
    public void setLat(Double v) { this.lat = v; }
    public Double getLng() { return lng; }
    public void setLng(Double v) { this.lng = v; }
    public String getAccInfo() { return accInfo; }
    public void setAccInfo(String v) { this.accInfo = v; }
    public boolean hasLocation() { return lat != null && lng != null; }
}
