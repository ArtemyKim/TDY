package com.tdy.prediction;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

import com.tdy.domain.bus.dto.Bus;
import com.tdy.domain.prediction.dto.PredictionInput;
import com.tdy.infra.ml.HttpSeatPredictor;

/**
 * 좌석 예측 AI 서버로 보내는 값 계산 검증 (FR-05): 앞차·뒤차 순번, 요청 본문.
 */
class HttpSeatPredictorTest {

    private static Bus busAt(Integer seq) {
        return new Bus("V" + seq, "P" + seq, null, null, seq, null, 20, null, false, false);
    }

    @Test
    void 앞차는_더_앞선_차_중_가장_가까운_차_뒤차는_뒤따르는_차_중_가장_가까운_차() {
        List<Bus> buses = List.of(busAt(3), busAt(10), busAt(14), busAt(30), busAt(null));
        assertEquals(14, PredictionInput.aheadOf(buses, 10));
        assertEquals(3, PredictionInput.behindOf(buses, 10));
    }

    @Test
    void 앞이나_뒤에_차가_없으면_null() {
        List<Bus> buses = List.of(busAt(10));
        assertNull(PredictionInput.aheadOf(buses, 10));
        assertNull(PredictionInput.behindOf(buses, 10));
    }

    @Test
    void 요청_본문은_없는_선택값을_빼고_2층버스만_lowPlate_2로_보낸다() {
        PredictionInput plain = new PredictionInput("232000073", "1004", "V1", 25, 10, 16, 7, 3, false, null, null, false);
        Map<String, Object> body = HttpSeatPredictor.requestBody(232000073L, plain);
        assertEquals(232000073L, body.get("routeId"));
        assertEquals(10, body.get("currentSeq"));
        assertEquals(25, body.get("currentSeats"));
        assertEquals(16, body.get("targetSeq"));
        assertFalse(body.containsKey("aheadSeq"));
        assertFalse(body.containsKey("behindSeq"));
        assertFalse(body.containsKey("lowPlate"));
        assertFalse(body.containsKey("vehId"));   // 숫자가 아닌 차량 ID(MOCK 등)는 보내지 않는다

        PredictionInput full = new PredictionInput("232000073", "1004", "232010101", 25, 10, 16, 7, 3, false, 14, 6, true);
        body = HttpSeatPredictor.requestBody(232000073L, full);
        assertEquals(14, body.get("aheadSeq"));
        assertEquals(6, body.get("behindSeq"));
        assertEquals(2, body.get("lowPlate"));
        assertEquals(232010101L, body.get("vehId"));
    }
}
