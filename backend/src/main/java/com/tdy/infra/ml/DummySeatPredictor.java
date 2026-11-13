package com.tdy.infra.ml;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.tdy.domain.prediction.SeatPredictor;
import com.tdy.domain.prediction.dto.HourlySeat;
import com.tdy.domain.prediction.dto.PredictionInput;
import com.tdy.domain.prediction.dto.PredictionResult;

/**
 * 규칙 기반 더미 좌석 예측기 (FR-05). resources/ml/dummy_model.json 의 계수를 읽는다.
 *   predictedSeat = max(0, round(currentSeat - stopsRemaining * seatDropPerStop * multiplier(hour) * holidayFactor))
 * 시간대별 곡선(hourly)은 같은 계수로 만든 합성 값이다.
 * 실제 학습 모델이 준비되면 OnnxSeatPredictor 로 교체한다.
 */
@Component
public class DummySeatPredictor implements SeatPredictor {

    private static final Logger log = LoggerFactory.getLogger(DummySeatPredictor.class);

    private String version = "dummy-0.1";
    private double intercept = 0.0;
    private double seatDropPerStop = 1.4;
    private double holidayMultiplier = 0.5;
    private final Map<Integer, Double> peakMultiplier = new HashMap<>();
    private double defaultConfidence = 0.5;

    public DummySeatPredictor(ObjectMapper objectMapper) {
        try (InputStream in = new ClassPathResource("ml/dummy_model.json").getInputStream()) {
            JsonNode n = objectMapper.readTree(in);
            version = n.path("version").asText(version);
            intercept = n.path("intercept").asDouble(intercept);
            seatDropPerStop = n.path("seatDropPerStop").asDouble(seatDropPerStop);
            holidayMultiplier = n.path("holidayMultiplier").asDouble(holidayMultiplier);
            JsonNode pm = n.path("peakMultiplier");
            pm.fields().forEachRemaining(e -> peakMultiplier.put(Integer.parseInt(e.getKey()), e.getValue().asDouble(1.0)));
        } catch (Exception e) {
            log.warn("dummy_model.json 로드 실패, 기본 계수 사용: {}", e.toString());
        }
        try (InputStream in = new ClassPathResource("ml/model_meta.json").getInputStream()) {
            JsonNode n = objectMapper.readTree(in);
            defaultConfidence = n.path("defaultConfidence").asDouble(defaultConfidence);
        } catch (Exception e) {
            log.debug("model_meta.json 없음: {}", e.toString());
        }
        // feature_spec.json 은 학습 코드와의 계약 문서이며 더미 모델은 읽지 않아도 동작한다.
        log.info("SeatPredictor 준비: {} (seatDropPerStop={}, peakHours={})", version, seatDropPerStop, peakMultiplier.keySet());
    }

    private double multiplier(int hour) {
        return peakMultiplier.getOrDefault(hour, 1.0);
    }

    @Override
    public PredictionResult predict(PredictionInput in) {
        if (in.currentSeat() == null) return new PredictionResult(null, 0.0, version);
        double holidayFactor = in.holiday() || in.weekday() >= 6 ? holidayMultiplier : 1.0;
        double drop = in.stopsRemaining() * seatDropPerStop * multiplier(in.hour()) * holidayFactor;
        int predicted = (int) Math.max(0, Math.round(in.currentSeat() - drop + intercept));
        // 남은 정류장이 많을수록 신뢰도를 낮춘다 (단순 가정)
        double confidence = Math.max(0.2, defaultConfidence + 0.4 - in.stopsRemaining() * 0.03);
        return new PredictionResult(predicted, Math.min(0.95, confidence), version);
    }

    @Override
    public List<HourlySeat> hourly(String routeId, String stopId) {
        // 정류장 순번 정보 없이 합성 곡선: 기준 좌석 30석에서 시간대 배수만큼 감소 (10정류장 가정)
        List<HourlySeat> out = new ArrayList<>();
        int baseSeat = 30;
        int stops = 10;
        for (int h = 5; h <= 23; h++) {
            double drop = stops * seatDropPerStop * multiplier(h) * 0.9;
            int seat = (int) Math.max(0, Math.round(baseSeat - drop));
            out.add(new HourlySeat(h, seat, level(seat)));
        }
        return out;
    }

    private static String level(int seat) {
        if (seat >= 15) return "여유";
        if (seat >= 5) return "보통";
        return "혼잡";
    }

    @Override
    public String modelVersion() {
        return version;
    }
}
