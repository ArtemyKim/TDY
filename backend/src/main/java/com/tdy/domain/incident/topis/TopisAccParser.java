package com.tdy.domain.incident.topis;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;

import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;

import com.tdy.domain.incident.model.Geometry;
import com.tdy.domain.incident.model.Incident;
import com.tdy.global.common.TimeUtil;
import com.tdy.global.common.TmProjection;

/**
 * TOPIS 돌발정보 XML 파서 + Incident 변환 (순수 함수 — 네트워크·DB·Spring 없이 테스트 가능).
 *
 * 응답 예 (http://openapi.seoul.go.kr:8088/{KEY}/xml/AccInfo/1/1000/):
 *   <AccInfo><list_total_count>63</list_total_count><RESULT><CODE>INFO-000</CODE>…</RESULT>
 *     <row><acc_id>1109082</acc_id><occr_date>20261107</occr_date><occr_time>132000</occr_time>
 *          <exp_clr_date>20261107</exp_clr_date><exp_clr_time>150000</exp_clr_time>
 *          <acc_type>A01</acc_type><acc_dtype>01B01</acc_dtype><link_id>1220021200</link_id>
 *          <grs80tm_x>205851.42</grs80tm_x><grs80tm_y>444016.38</grs80tm_y>
 *          <acc_info>남부순환로 (학여울역 → 대치역) 5차로 추돌사고</acc_info><acc_road_code>010</acc_road_code></row> …
 * 주의: occr_time 이 "1000"(HHmm) 과 "130000"(HHmmss) 두 형식으로 섞여 온다.
 */
public final class TopisAccParser {

    /** INFO-000 정상, INFO-200 해당 데이터 없음(정상 0건). 그 밖(인증키 오류 등)은 실패 */
    public record Page(String code, String message, int total, List<TopisAcc> rows) {
        public boolean ok() { return "INFO-000".equals(code) || "INFO-200".equals(code); }
    }

    /** 코드표 기본값 — 열린데이터광장 AccMainCode/AccSubCode 를 못 받을 때만 쓴다 (2026-11 확인분) */
    public static final Map<String, String> DEFAULT_MAIN = Map.of(
            "A01", "교통사고", "A02", "차량고장", "A03", "보행사고", "A04", "공사", "A05", "낙하물");
    public static final Map<String, String> DEFAULT_SUB = Map.of(
            "01B01", "추돌사고", "01B03", "전복사고", "01B04", "차량화재", "01B05", "전도사고", "02B01", "차량고장");

    private static final Pattern P_CONSTRUCTION = Pattern.compile("공사|보수|정비|굴착|포장");
    private static final Pattern P_PROTEST = Pattern.compile("집회|시위|행진");
    private static final Pattern P_EVENT = Pattern.compile("행사|축제|마라톤|대회|퍼레이드");
    private static final Pattern P_ACCIDENT = Pattern.compile("사고|고장|낙하물|화재|추돌|전복|충돌");

    private TopisAccParser() {}

    // ───────────── XML ─────────────
    public static Page parsePage(String xml) {
        Document doc = dom(xml);
        String code = text(doc.getDocumentElement(), "CODE");
        String msg = text(doc.getDocumentElement(), "MESSAGE");
        int total = toInt(text(doc.getDocumentElement(), "list_total_count"), 0);
        List<TopisAcc> rows = new ArrayList<>();
        NodeList list = doc.getElementsByTagName("row");
        for (int i = 0; i < list.getLength(); i++) {
            TopisAcc a = toAcc((Element) list.item(i));
            if (a != null) rows.add(a);
        }
        return new Page(code, msg, total, rows);
    }

    /** AccMainCode / AccSubCode 응답 → {코드: 이름} */
    public static Map<String, String> parseCodes(String xml, String codeTag, String nameTag) {
        Map<String, String> out = new LinkedHashMap<>();
        NodeList list = dom(xml).getElementsByTagName("row");
        for (int i = 0; i < list.getLength(); i++) {
            Element r = (Element) list.item(i);
            String c = text(r, codeTag), n = text(r, nameTag);
            if (c != null && n != null) out.put(c, n);
        }
        return out;
    }

    static TopisAcc toAcc(Element r) {
        String id = text(r, "acc_id");
        if (id == null) return null;
        TopisAcc a = new TopisAcc();
        a.setAccId(id);
        a.setAccType(text(r, "acc_type"));
        a.setAccDtype(text(r, "acc_dtype"));
        a.setOccrAt(at(text(r, "occr_date"), text(r, "occr_time")));
        a.setExpClrAt(at(text(r, "exp_clr_date"), text(r, "exp_clr_time")));
        a.setLinkId(text(r, "link_id"));
        a.setAccRoadCode(text(r, "acc_road_code"));
        a.setAccInfo(clean(text(r, "acc_info")));
        Double x = toDouble(text(r, "grs80tm_x")), y = toDouble(text(r, "grs80tm_y"));
        a.setTmX(x);
        a.setTmY(y);
        if (x != null && y != null && x > 0 && y > 0) {
            double[] ll = TmProjection.toLatLng(x, y, TmProjection.guessEpsg(y));
            if (ll[0] > 33 && ll[0] < 39 && ll[1] > 124 && ll[1] < 132) { // 한반도 밖 이상값은 버림
                a.setLat(Math.round(ll[0] * 1e7) / 1e7);
                a.setLng(Math.round(ll[1] * 1e7) / 1e7);
            }
        }
        return a;
    }

    /** "20261107" + "1000" | "130000" | "0500" | "240000" → 서울 시각. 날짜가 없으면 null */
    static OffsetDateTime at(String date, String time) {
        if (date == null || !date.matches("\\d{8}")) return null;
        try {
            LocalDate d = LocalDate.of(Integer.parseInt(date.substring(0, 4)), Integer.parseInt(date.substring(4, 6)),
                    Integer.parseInt(date.substring(6, 8)));
            int h = 0, m = 0, s = 0;
            String t = time == null ? "" : time.replaceAll("\\D", "");
            if (t.length() == 3 || t.length() == 5) t = "0" + t;      // "930" → "0930"
            if (t.length() >= 4) { h = Integer.parseInt(t.substring(0, 2)); m = Integer.parseInt(t.substring(2, 4)); }
            if (t.length() >= 6) s = Integer.parseInt(t.substring(4, 6));
            LocalDateTime dt = d.atStartOfDay().plusHours(h).plusMinutes(m).plusSeconds(s); // 24:00 → 다음날 00:00
            return dt.atZone(TimeUtil.SEOUL).toOffsetDateTime();
        } catch (Exception e) {
            return null;
        }
    }

    // ───────────── Incident 변환 ─────────────
    /** 앱 공용 incidents 행으로 변환. 좌표가 없거나 발생 시각이 없으면 null (영향 계산 불가) */
    public static Incident toIncident(TopisAcc a, int radiusM) {
        if (!a.hasLocation() || a.getOccrAt() == null) return null;
        String kind = kindOf(a);
        Incident i = new Incident();
        i.setKind(kind);
        String label = a.getAccDtypeNm() != null ? a.getAccDtypeNm() : a.getAccTypeNm() != null ? a.getAccTypeNm() : Incident.kindLabelOf(kind);
        String info = a.getAccInfo() == null ? "" : a.getAccInfo();
        String title = "[" + label + "] " + info;
        i.setTitle(cut(title, 60));
        i.setPlaceText(cut(info, 300));
        i.setStartsAt(a.getOccrAt());
        OffsetDateTime end = a.getExpClrAt();
        if (end == null || !end.isAfter(a.getOccrAt())) {
            // 해제 예정이 없거나 이상하면: 사고·고장 2시간, 그 밖은 그날 끝까지 (목록에서 사라지면 수집 잡이 바로 종료 처리)
            end = "ACCIDENT".equals(kind) ? a.getOccrAt().plusHours(2)
                    : a.getOccrAt().toLocalDate().plusDays(1).atStartOfDay(TimeUtil.SEOUL).toOffsetDateTime();
        }
        i.setEndsAt(end);
        i.setSource("TOPIS");
        i.setSourceRef("acc-" + a.getAccId());
        i.setConfidence("HIGH");
        i.setGeometry(Geometry.point(a.getLat(), a.getLng(), radiusM));
        return i;
    }

    /**
     * 대분류·세부 이름과 내용 글자로 앱의 kind 를 정한다: CONSTRUCTION | PROTEST | EVENT | ACCIDENT | CONTROL.
     * 집회·행사는 세부 분류(10B02 집회 / 10B03 행사 / 10B01 훈련)로 가른다 — 대분류 이름이 "집회및행사" 라서
     * 대분류까지 넣고 "집회" 를 찾으면 "차 없는 거리" 같은 행사가 전부 집회로 잡힌다.
     */
    public static String kindOf(TopisAcc a) {
        String main = nz(a.getAccTypeNm()), sub = nz(a.getAccDtypeNm()), info = nz(a.getAccInfo());
        String names = main + " " + sub;
        if (P_CONSTRUCTION.matcher(names).find()) return "CONSTRUCTION";
        if (P_PROTEST.matcher(sub).find()) return "PROTEST";
        if (P_EVENT.matcher(sub).find() || sub.contains("훈련")) return "EVENT";
        if (P_PROTEST.matcher(info).find()) return "PROTEST";   // 세부 분류가 없을 때: 내용 글자로
        if (P_EVENT.matcher(info).find()) return "EVENT";
        if (P_EVENT.matcher(main).find()) return "EVENT";       // 대분류 "집회및행사" 뿐이고 내용에 단서가 없으면 행사로
        if (P_ACCIDENT.matcher(names).find()) return "ACCIDENT";
        if (P_CONSTRUCTION.matcher(info).find()) return "CONSTRUCTION";
        if (P_ACCIDENT.matcher(info).find()) return "ACCIDENT";
        return "CONTROL";
    }

    /** 코드표로 이름 채우기 */
    public static void applyCodes(TopisAcc a, Map<String, String> main, Map<String, String> sub) {
        if (a.getAccType() != null) a.setAccTypeNm(main.getOrDefault(a.getAccType(), DEFAULT_MAIN.get(a.getAccType())));
        if (a.getAccDtype() != null) a.setAccDtypeNm(sub.getOrDefault(a.getAccDtype(), DEFAULT_SUB.get(a.getAccDtype())));
    }

    // ───────────── 도우미 ─────────────
    private static Document dom(String xml) {
        try {
            DocumentBuilderFactory f = DocumentBuilderFactory.newInstance();
            f.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true); // XXE 차단
            f.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
            f.setExpandEntityReferences(false);
            DocumentBuilder b = f.newDocumentBuilder();
            return b.parse(new ByteArrayInputStream(xml.trim().getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            throw new IllegalStateException("TOPIS 응답이 XML 이 아닙니다: " + cut(xml == null ? "null" : xml, 120), e);
        }
    }

    private static String text(Element parent, String tag) {
        NodeList l = parent.getElementsByTagName(tag);
        if (l.getLength() == 0) return null;
        Node n = l.item(0);
        String t = n.getTextContent();
        return t == null || t.isBlank() ? null : t.trim();
    }

    private static String clean(String s) {
        return s == null ? null : s.replaceAll("\\s+", " ").trim();
    }

    private static String cut(String s, int n) {
        return s.length() > n ? s.substring(0, n - 1) + "…" : s;
    }

    private static String nz(String s) { return s == null ? "" : s; }

    private static int toInt(String s, int def) {
        try { return Integer.parseInt(s); } catch (Exception e) { return def; }
    }

    private static Double toDouble(String s) {
        try { return s == null ? null : Double.valueOf(s); } catch (Exception e) { return null; }
    }
}
