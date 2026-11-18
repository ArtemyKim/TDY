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
