package com.tdy.domain.incident.citydata;

import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.tdy.domain.incident.model.Geometry;
import com.tdy.domain.incident.model.Incident;
import com.tdy.global.common.GeoUtil;

/**
 * 서울시 실시간 도시데이터(citydata) JSON 파서 + 인파 이례상황 변환 (순수 함수 — 네트워크·DB·Spring 없이 테스트 가능).
 *
 * 요청: http://openapi.seoul.go.kr:8088/{KEY}/json/citydata/1/5/{장소명 또는 장소코드}
 * 쓰는 필드 (서울시 매뉴얼 기준 이름. 응답을 감싸는 모양이 달라도 AREA_NM 이 있는 객체를 찾아 읽는다):
 *   AREA_NM                                   장소명
 *   LIVE_PPLTN_STTS[0].AREA_CONGEST_LVL       혼잡도: 여유 | 보통 | 약간 붐빔 | 붐빔
 *   LIVE_PPLTN_STTS[0].AREA_PPLTN_MIN / MAX   실시간 인구 추정 범위
 *   LIVE_PPLTN_STTS[0].PPLTN_TIME             인구 기준 시각
 *   ROAD_TRAFFIC_STTS.AVG_ROAD_DATA.ROAD_TRAFFIC_IDX / _SPD   주변 도로 평균: 원활 | 서행 | 정체, km/h
 *   BUS_STN_STTS[].BUS_STN_NM / BUS_ARS_ID / BUS_STN_X(경도) / BUS_STN_Y(위도)   서울시가 그 장소에 묶은 정류장
 *
 * 안내 단계 (측정값만으로 정한다 — 지연 분은 만들지 않는다). 어느 혼잡도부터 올릴지는 minLevel 로 받는다
 * (tdy.incident.citydata-min-level: 3 = 약간 붐빔부터(기본), 4 = 붐빔만 — 붐빔만 올리면 출퇴근 시간대 말고는 지도가 거의 빈다):
 *   붐빔      + 도로 서행·정체 → "승차 혼잡 + 지연 가능"   /  + 도로 원활 → "승차 혼잡"
 *   약간 붐빔 + 도로 서행·정체 → "다소 혼잡 + 지연 가능"   /  + 도로 원활 → "다소 혼잡"
 *   그 외                      → 이례상황 아님 (지도에 올리지 않음)
 */
public final class CitydataParser {

    private static final ObjectMapper OM = new ObjectMapper();

    public static final Map<String, Integer> LEVEL = Map.of("여유", 1, "보통", 2, "약간 붐빔", 3, "붐빔", 4);
    public static final Map<String, Integer> ROAD = Map.of("원활", 1, "서행", 2, "정체", 3);

    /** 정류장 하나 */
    public record Stop(String name, String arsId, double lat, double lng) {}

    /** 장소 하나의 지금 상태 */
    public record Snapshot(String areaName, String congestLevel, Integer ppltnMin, Integer ppltnMax, String ppltnTime,
                           String roadIdx, Integer roadSpeed, List<Stop> stops, String resultCode, String resultMessage) {
        public int level() { return LEVEL.getOrDefault(congestLevel == null ? "" : congestLevel.trim(), 0); }
        public boolean roadSlow() { return ROAD.getOrDefault(roadIdx == null ? "" : roadIdx.trim(), 0) >= 2; }
        /** 혼잡도가 minLevel(3 = 약간 붐빔, 4 = 붐빔) 이상일 때만 안내: 0 = 안내 없음, 1 = 혼잡, 2 = 혼잡 + 지연 가능 */
        public int stage(int minLevel) { return level() < minLevel ? 0 : roadSlow() ? 2 : 1; }
        /** "붐빔" 보다 한 단계 낮은 "약간 붐빔" 인가 (안내 문구를 약하게, 루틴 푸시는 보내지 않는다) */
        public boolean mild() { return level() == 3; }
    }

    /** "약간 붐빔" 이례상황의 제목에 들어가는 글자 — RoutineScheduler 가 이 글자로 푸시 대상에서 뺀다 */
    public static final String MILD_LABEL = "약간 붐빔";

    private CitydataParser() {}

    /**
     * 응답 문자열 → Snapshot. 장소를 찾지 못하면 resultCode/Message 만 채운 Snapshot (areaName null).
     * JSON 이 아니면 예외.
     */
    public static Snapshot parse(String json) throws Exception {
        JsonNode root = OM.readTree(json);
        JsonNode result = findField(root, "RESULT", 0);
        String code = text(result, "RESULT.CODE", "CODE");
        String msg = text(result, "RESULT.MESSAGE", "MESSAGE");
        JsonNode c = findWithField(root, "AREA_NM", 0);
        if (c == null) return new Snapshot(null, null, null, null, null, null, null, List.of(), code, msg);

        JsonNode live = first(c.get("LIVE_PPLTN_STTS"));
        JsonNode roadAll = c.get("ROAD_TRAFFIC_STTS");
        JsonNode avg = roadAll == null ? null : first(roadAll.has("AVG_ROAD_DATA") ? roadAll.get("AVG_ROAD_DATA") : roadAll);

        List<Stop> stops = new ArrayList<>();
        Set<String> seen = new LinkedHashSet<>();
        for (JsonNode s : iter(c.get("BUS_STN_STTS"))) {
            Double lng = num(s, "BUS_STN_X"), lat = num(s, "BUS_STN_Y");
            if (lat == null || lng == null || lat < 33 || lat > 39 || lng < 124 || lng > 132) continue; // 좌표 없는 정류장·이상값 제외
            String ars = text(s, "BUS_ARS_ID");
            String name = text(s, "BUS_STN_NM");
            if (!seen.add(ars != null ? ars : name + lat + lng)) continue;
            stops.add(new Stop(name, ars, lat, lng));
        }
        return new Snapshot(text(c, "AREA_NM"), text(live, "AREA_CONGEST_LVL"),
                intOf(num(live, "AREA_PPLTN_MIN")), intOf(num(live, "AREA_PPLTN_MAX")), text(live, "PPLTN_TIME"),
                text(avg, "ROAD_TRAFFIC_IDX"), intOf(num(avg, "ROAD_TRAFFIC_SPD")), stops, code, msg);
    }

    /**
     * 안내 단계가 있으면 인파 이례상황(kind CROWD, source CITYDATA)으로 바꾼다. 없거나 정류장 좌표가 없으면 null.
     * 영역 = 서울시가 묶은 정류장들의 가운데 + 그 정류장들을 모두 덮는 반경 (임의 반경이 아니라 정류장 기준).
     */
    public static Incident toIncident(Snapshot s, OffsetDateTime startsAt, OffsetDateTime endsAt, int minRadius, int maxRadius, int minLevel) {
        if (s == null || s.areaName() == null || s.stage(minLevel) == 0 || s.stops().isEmpty()) return null;
        double lat = s.stops().stream().mapToDouble(Stop::lat).average().orElse(0);
        double lng = s.stops().stream().mapToDouble(Stop::lng).average().orElse(0);
        double far = 0;
        for (Stop st : s.stops()) far = Math.max(far, GeoUtil.distanceM(lat, lng, st.lat(), st.lng()));
        int radius = (int) Math.round(Math.max(minRadius, Math.min(maxRadius, far + 80))); // 가장 먼 정류장 + 80m

        Incident i = new Incident();
        i.setKind("CROWD");
        boolean delay = s.stage(minLevel) == 2;
        boolean mild = s.mild();
        i.setTitle(cut(s.areaName() + " 인파 " + (mild ? MILD_LABEL : "붐빔") + (delay ? " · 주변 도로 " + s.roadIdx() : ""), 60));
        StringBuilder place = new StringBuilder(s.areaName()).append(" — 인파 ").append(s.congestLevel());
        if (s.ppltnMin() != null) place.append(" (").append(man(s.ppltnMin())).append("~").append(man(s.ppltnMax() != null ? s.ppltnMax() : s.ppltnMin())).append("만 명)");
        if (s.roadIdx() != null) place.append(", 주변 도로 ").append(s.roadIdx());
        if (s.roadSpeed() != null) place.append(" 평균 ").append(s.roadSpeed()).append("km/h");
        place.append(" · 정류장 ").append(s.stops().size()).append("곳");
        i.setPlaceText(cut(place.toString(), 300));
        // 앱에서 칩·팝업에 보이는 안내 문구. "몇 분 지연"은 근거가 없어 쓰지 않는다
        if (mild) {
            i.setDetourText(delay ? "다소 혼잡 + 지연 가능 · 주변 도로가 느려요"
                                  : "다소 혼잡 · 평소보다 사람이 많아요");
        } else {
            i.setDetourText(delay ? "승차 혼잡 + 지연 가능 · 주변 도로가 느려요"
                                  : "승차 혼잡 · 좌석이 평소보다 빨리 찰 수 있어요");
        }
        i.setStartsAt(startsAt);
        i.setEndsAt(endsAt);
        i.setSource("CITYDATA");
        i.setSourceRef("area-" + s.areaName());
        i.setConfidence(mild ? "MEDIUM" : "HIGH");
        i.setGeometry(Geometry.point(lat, lng, radius));
        return i;
    }

    // ───────────── JSON 도우미 ─────────────

    /** 객체 트리에서 이 이름의 필드를 가진 첫 객체 */
    static JsonNode findWithField(JsonNode n, String field, int depth) {
        if (n == null || depth > 6) return null;
        if (n.isObject() && n.has(field)) return n;
        for (JsonNode ch : n) { JsonNode r = findWithField(ch, field, depth + 1); if (r != null) return r; }
        return null;
    }

    /** 객체 트리에서 이 이름의 필드 값 */
    static JsonNode findField(JsonNode n, String field, int depth) {
        if (n == null || depth > 6) return null;
        if (n.isObject() && n.has(field)) return n.get(field);
        for (JsonNode ch : n) { JsonNode r = findField(ch, field, depth + 1); if (r != null) return r; }
        return null;
    }

    private static JsonNode first(JsonNode n) {
        if (n == null || n.isNull()) return null;
        return n.isArray() ? (n.size() > 0 ? n.get(0) : null) : n;
    }

    private static Iterable<JsonNode> iter(JsonNode n) {
        if (n == null || n.isNull()) return List.of();
        if (n.isArray()) return n;
        return List.of(n);
    }

    private static String text(JsonNode n, String... names) {
        if (n == null) return null;
        for (String name : names) {
            JsonNode v = n.get(name);
            if (v != null && !v.isNull() && !v.asText().isBlank()) return v.asText().trim();
        }
        return null;
    }

    private static Double num(JsonNode n, String name) {
        String t = text(n, name);
        if (t == null) return null;
        try { return Double.parseDouble(t.replace(",", "")); } catch (NumberFormatException e) { return null; }
    }

    private static Integer intOf(Double d) { return d == null ? null : (int) Math.round(d); }

    private static String man(int n) { return String.format("%.1f", n / 10000.0); }

    private static String cut(String s, int max) { return s == null || s.length() <= max ? s : s.substring(0, max); }

}
