package com.tdy.transit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.InputStream;
import java.util.List;

import org.junit.jupiter.api.Test;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.tdy.domain.transit.dto.Itinerary;
import com.tdy.domain.transit.dto.Leg;
import com.tdy.domain.transit.service.LegMatcher;
import com.tdy.infra.external.kakao.KakaoTransitParser;

/**
 * 카카오 대중교통 응답 파서 테스트 — 네트워크·DB 없이 실제 응답 저장본(고촌 → 충정로역, 14개 경로)으로 돌린다.
 * 실행: VS Code 테스트 탭 ▶ 또는 mvn test  (Eclipse: 파일 우클릭 → Run As → JUnit Test)
 */
class KakaoTransitParserTest {

    private List<Itinerary> parse() throws Exception {
        try (InputStream in = getClass().getResourceAsStream("/kakao_gochon_to_chungjeongno.json")) {
            return KakaoTransitParser.parse(new ObjectMapper().readTree(in), "집", "회사");
        }
    }

    @Test
    void 경로_14개가_파싱되고_첫_경로는_1004_단독_버스() throws Exception {
        List<Itinerary> list = parse();
        assertEquals(14, list.size());
        Itinerary first = list.get(0);
        assertEquals("BUS", first.firstMode());
        assertEquals(51, first.totalMin());
        assertEquals(3200, first.fare());
        Leg bus = first.legs().get(0);
        assertTrue(bus.isBus());
        assertEquals(1, bus.routes().size());
        assertEquals("1004", bus.routes().get(0).number());
        assertEquals("직행", bus.routes().get(0).type());
        assertEquals(277, bus.points().size());
        assertEquals(8, bus.stops()); // 정류장 9개 → 승차 제외 8개
    }

    @Test
    void 환승_도보는_WALKING_구간으로_오고_지하철은_호선명이_있다() throws Exception {
        Itinerary it = parse().get(1); // 김포골드 → 도보 → 5호선
        assertEquals("SUBWAY", it.firstMode());
        assertEquals("SUBWAY", it.legs().get(0).mode());
        assertEquals("김포골드", it.legs().get(0).line());
        assertEquals("WALK", it.legs().get(1).mode());
        assertEquals(3, it.legs().get(1).points().size());
        assertEquals("5호선", it.legs().get(2).line());
    }

    @Test
    void 같은_구간의_노선_묶음과_요금_min_max() throws Exception {
        Itinerary it = parse().get(12); // 3000-1 외 1 → 271 외 11
        Leg second = it.legs().get(1);
        assertEquals(12, second.routes().size());
        assertEquals(3000, it.fare());
        assertEquals(3200, it.fareMax());
    }

    @Test
    void 노선_번호_꼬리표_제거() {
        assertEquals("8641", LegMatcher.normalizeNumber("8641(평일)"));
        assertEquals("서울02", LegMatcher.normalizeNumber("서울02(평일 출근)"));
        assertEquals("N62", LegMatcher.normalizeNumber("N62(심야)"));
        assertEquals("1004", LegMatcher.normalizeNumber(" 1004 "));
    }

    @Test
    void 스냅샷_JSON_왕복() throws Exception {
        ObjectMapper om = new ObjectMapper();
        Itinerary it = parse().get(0);
        Itinerary back = om.readValue(om.writeValueAsString(it), Itinerary.class);
        assertEquals(it.legs().size(), back.legs().size());
        assertEquals("1004", back.legs().get(0).number());
        assertNotNull(back.legs().get(0).from());
    }
}
