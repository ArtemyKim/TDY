package com.tdy.incident;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.time.OffsetDateTime;

import org.junit.jupiter.api.Test;

import com.tdy.domain.incident.citydata.CitydataParser;
import com.tdy.domain.incident.model.Incident;

/** 서울시 실시간 도시데이터 파싱·안내 단계 (예시 응답 — 실제 응답 모양은 서울시 매뉴얼 기준) */
class CitydataParserTest {

    private static String sample(String level, String road) {
        return "{\"CITYDATA\":{\"AREA_NM\":\"잠실종합운동장\",\"LIVE_PPLTN_STTS\":[{\"AREA_CONGEST_LVL\":\"" + level + "\","
                + "\"AREA_PPLTN_MIN\":\"52000\",\"AREA_PPLTN_MAX\":\"54000\"}],"
                + "\"ROAD_TRAFFIC_STTS\":{\"AVG_ROAD_DATA\":{\"ROAD_TRAFFIC_IDX\":\"" + road + "\",\"ROAD_TRAFFIC_SPD\":14}},"
                + "\"BUS_STN_STTS\":[{\"BUS_STN_NM\":\"종합운동장역\",\"BUS_ARS_ID\":\"24131\",\"BUS_STN_X\":\"127.0730\",\"BUS_STN_Y\":\"37.5110\"},"
                + "{\"BUS_STN_NM\":\"잠실종합운동장\",\"BUS_ARS_ID\":\"24138\",\"BUS_STN_X\":\"127.0760\",\"BUS_STN_Y\":\"37.5160\"},"
                + "{\"BUS_STN_NM\":\"좌표없음\",\"BUS_ARS_ID\":\"1\"}]},"
                + "\"RESULT\":{\"RESULT.CODE\":\"INFO-000\",\"RESULT.MESSAGE\":\"정상 처리되었습니다.\"}}";
    }

    @Test
    void 붐빔_서행이면_지연_가능() throws Exception {
        CitydataParser.Snapshot s = CitydataParser.parse(sample("붐빔", "서행"));
        assertEquals("잠실종합운동장", s.areaName());
        assertEquals(2, s.stops().size()); // 좌표 없는 정류장 제외
        assertEquals(2, s.stage(3));
        Incident i = CitydataParser.toIncident(s, OffsetDateTime.now(), OffsetDateTime.now().plusMinutes(30), 250, 800, 3);
        assertNotNull(i);
        assertEquals("CROWD", i.getKind());
        assertEquals("area-잠실종합운동장", i.getSourceRef());
        assertEquals("잠실종합운동장 인파 붐빔 · 주변 도로 서행", i.getTitle());
        assertEquals("HIGH", i.getConfidence());
    }

    @Test
    void 붐빔_원활이면_승차_혼잡만() throws Exception {
        assertEquals(1, CitydataParser.parse(sample("붐빔", "원활")).stage(3));
    }

    @Test
    void 약간_붐빔은_기본_설정에서_약한_문구로_올린다() throws Exception {
        CitydataParser.Snapshot s = CitydataParser.parse(sample("약간 붐빔", "정체"));
        assertEquals(2, s.stage(3)); // 최소 혼잡도 3(기본) = 약간 붐빔부터
        Incident i = CitydataParser.toIncident(s, OffsetDateTime.now(), OffsetDateTime.now().plusMinutes(30), 250, 800, 3);
        assertNotNull(i);
        assertEquals("잠실종합운동장 인파 약간 붐빔 · 주변 도로 정체", i.getTitle()); // RoutineScheduler 가 "약간 붐빔" 글자로 푸시에서 뺀다
        assertEquals("다소 혼잡 + 지연 가능 · 주변 도로가 느려요", i.getDetourText());
        assertEquals("MEDIUM", i.getConfidence());
    }

    @Test
    void 최소_혼잡도를_4로_두면_붐빔만() throws Exception {
        CitydataParser.Snapshot s = CitydataParser.parse(sample("약간 붐빔", "정체"));
        assertEquals(0, s.stage(4));
        assertNull(CitydataParser.toIncident(s, OffsetDateTime.now(), OffsetDateTime.now(), 250, 800, 4));
    }

    @Test
    void 보통_이하는_이례상황_아님() throws Exception {
        CitydataParser.Snapshot s = CitydataParser.parse(sample("보통", "정체"));
        assertEquals(0, s.stage(3));
        assertNull(CitydataParser.toIncident(s, OffsetDateTime.now(), OffsetDateTime.now(), 250, 800, 3));
    }

    @Test
    void 오류_응답은_장소_없음() throws Exception {
        CitydataParser.Snapshot s = CitydataParser.parse("{\"RESULT\":{\"RESULT.CODE\":\"ERROR-500\",\"RESULT.MESSAGE\":\"없음\"}}");
        assertNull(s.areaName());
        assertEquals("ERROR-500", s.resultCode());
    }
}
