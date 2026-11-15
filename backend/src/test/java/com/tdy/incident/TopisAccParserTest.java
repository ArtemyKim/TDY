package com.tdy.incident;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.util.Map;

import org.junit.jupiter.api.Test;

import com.tdy.domain.incident.model.Incident;
import com.tdy.domain.incident.topis.TopisAcc;
import com.tdy.domain.incident.topis.TopisAccParser;
import com.tdy.global.common.GeoUtil;
import com.tdy.global.common.TmProjection;

/** 서울시 실시간 돌발정보(TOPIS) 파서 테스트 (네트워크·DB 없음). resources/topis/accinfo_sample.xml = 2026-11-07 실제 응답(sample 키) */
class TopisAccParserTest {

    private static String sample() throws Exception {
        try (var in = TopisAccParserTest.class.getResourceAsStream("/topis/accinfo_sample.xml")) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    @Test
    void 샘플_5건_파싱_좌표변환_종류분류() throws Exception {
        TopisAccParser.Page p = TopisAccParser.parsePage(sample());
        assertTrue(p.ok());
        assertEquals(5, p.rows().size());

        TopisAcc crash = p.rows().get(4);
        TopisAccParser.applyCodes(crash, Map.of(), Map.of());
        assertEquals("1109082", crash.getAccId());
        assertEquals("추돌사고", crash.getAccDtypeNm());
        // 학여울역~대치역 사이 (두 역 중간에서 500m 이내)
        assertTrue(GeoUtil.distanceM(crash.getLat(), crash.getLng(), 37.4956, 127.0671) < 500);

        Incident i = TopisAccParser.toIncident(crash, 300);
        assertNotNull(i);
        assertEquals("ACCIDENT", i.getKind());
        assertEquals("TOPIS", i.getSource());
        assertEquals("acc-1109082", i.getSourceRef());
        assertEquals("2026-11-07T13:20:00+09:00", i.getStartsAt());   // occr_time "132000"
        assertEquals(300, i.getGeometry().getRadiusM());

        assertEquals("CONSTRUCTION", TopisAccParser.kindOf(withCodes(p.rows().get(0))));
        assertEquals("EVENT", TopisAccParser.kindOf(p.rows().get(2)));     // 축제
        assertEquals("PROTEST", TopisAccParser.kindOf(p.rows().get(3)));   // 행진
        assertEquals("2026-11-07T05:00:00+09:00", TopisAccParser.toIncident(p.rows().get(2), 300).getStartsAt()); // "0500"
    }

    @Test
    void 집회와_행사는_세부분류로_가른다() {
        // 대분류 이름이 "집회및행사" 라서, 세부가 "행사" 인 "차 없는 거리" 가 집회로 잡히던 문제 (2026-11-15 실제 응답)
        assertEquals("EVENT", TopisAccParser.kindOf(acc("집회및행사", "행사", "- 신촌 연세로 차 없는 거리 - 운영시간 : 매주 일요일 09:00 ~ 22:00")));
        assertEquals("PROTEST", TopisAccParser.kindOf(acc("집회및행사", "집회", "-18:00∼20:00 홍대입구역 7번출구(1개차로)↔홍대입구역사거리")));
        assertEquals("EVENT", TopisAccParser.kindOf(acc("집회및행사", "훈련", "민방위 훈련 교통통제")));
        assertEquals("EVENT", TopisAccParser.kindOf(acc("집회및행사", null, "세종대로 양방향 통제")));
        assertEquals("CONSTRUCTION", TopisAccParser.kindOf(acc("공사", "시설물보수", "을지로 (시청앞광장 → 서울프라자호텔) 3차로 시설물보수")));
        assertEquals("ACCIDENT", TopisAccParser.kindOf(acc("교통사고", "추돌사고", "남부순환로 (학여울역 → 대치역) 5차로 추돌사고")));
    }

    private static TopisAcc acc(String typeNm, String dtypeNm, String info) {
        TopisAcc a = new TopisAcc();
        a.setAccTypeNm(typeNm);
        a.setAccDtypeNm(dtypeNm);
        a.setAccInfo(info);
        return a;
    }

    @Test
    void 데이터없음은_정상_인증키오류는_실패() {
        assertTrue(TopisAccParser.parsePage("<RESULT><CODE>INFO-200</CODE><MESSAGE>해당하는 데이터가 없습니다.</MESSAGE></RESULT>").ok());
        assertFalse(TopisAccParser.parsePage("<RESULT><CODE>INFO-100</CODE><MESSAGE>인증키가 유효하지 않습니다.</MESSAGE></RESULT>").ok());
    }

    @Test
    void TM_5181_역변환_서울시청() {
        double[] ll = TmProjection.toLatLng(198051.51115402827, 451862.30131730915, 5181); // pyproj/QGIS 기준값
        assertEquals(37.5662952, ll[0], 1e-7);
        assertEquals(126.9779451, ll[1], 1e-7);
        assertEquals(5181, TmProjection.guessEpsg(451862));
        assertEquals(5186, TmProjection.guessEpsg(551862));
    }

    private static TopisAcc withCodes(TopisAcc a) {
        TopisAccParser.applyCodes(a, Map.of(), Map.of());
        return a;
    }
}
