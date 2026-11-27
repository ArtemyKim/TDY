package com.tdy.infra.ml;

import java.time.Duration;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Supplier;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import com.fasterxml.jackson.databind.JsonNode;
import com.tdy.domain.prediction.SeatPredictor;
import com.tdy.domain.prediction.dto.HourlySeat;
import com.tdy.domain.prediction.dto.PredictionInput;
import com.tdy.domain.prediction.dto.PredictionResult;
import com.tdy.global.config.TdyProperties;

/**
 * 좌석 예측 AI 서버(TDY_ai, FastAPI)를 HTTP 로 부르는 예측기 (FR-05). tdy.ai.enabled=true 일 때만 켜지고
 * DummySeatPredictor 대신 쓰인다.
 * - 예측할 수 없으면 predictedSeat = null: AI 가 모르는 노선, 수요 데이터 없음, 좌석 정보 없음, AI 서버 장애.
 * - AI 서버가 응답하지 않으면 한 번 더 시도하고, 또 실패하면 retry-seconds 동안은 부르지 않는다
 *   (정류장 화면 하나가 차량 수만큼 예측을 부르므로, 꺼진 서버를 매번 기다리면 화면이 멈춘다).
 * - 시간대별 곡선(hourly)은 AI 서버에 대응 기능이 없어 기존 DummySeatPredictor 값을 그대로 쓴다.
 */
@Component
@Primary
@ConditionalOnProperty(prefix = "tdy.ai", name = "enabled", havingValue = "true")
public class HttpSeatPredictor implements SeatPredictor {

    private static final Logger log = LoggerFactory.getLogger(HttpSeatPredictor.class);
    private static final String VERSION = "tdy-ai-http";

    private final RestClient client;
    private final DummySeatPredictor dummy;
    private final long retryMillis;

    /** AI 서버가 예측할 수 있는 노선 ID. 아직 못 받았으면 null (다음 호출 때 다시 받는다) */
    private volatile Set<String> supportedRoutes;
    /** 이 시각(ms)까지는 AI 서버를 부르지 않는다 */
    private volatile long blockedUntil;

    public HttpSeatPredictor(TdyProperties props, RestClient.Builder builder, DummySeatPredictor dummy) {
        TdyProperties.Ai ai = props.getAi();
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofMillis(Math.min(1000, ai.getTimeoutMs())));
        factory.setReadTimeout(Duration.ofMillis(ai.getTimeoutMs()));
        this.client = builder.baseUrl(ai.getBaseUrl()).requestFactory(factory).build();
        this.dummy = dummy;
        this.retryMillis = ai.getRetrySeconds() * 1000L;
        log.info("SeatPredictor 준비: {} ({}, 타임아웃 {}ms)", VERSION, ai.getBaseUrl(), ai.getTimeoutMs());
    }

    @Override
    public PredictionResult predict(PredictionInput in) {
        if (in.currentSeat() == null) return none();
        // 이미 목표 정류장에 와 있는 차량은 예측할 구간이 없으므로 현재 좌석 그대로
        if (in.stopsRemaining() == 0) return new PredictionResult(in.currentSeat(), 1.0, VERSION);
        if (System.currentTimeMillis() < blockedUntil) return none();

        Long routeId = parseId(in.routeId());
        if (routeId == null) return none();
        long started = System.currentTimeMillis();
        JsonNode res = callWithRetry(() -> {
            if (supportedRoutes == null) supportedRoutes = fetchSupportedRoutes();
            if (!supportedRoutes.contains(in.routeId())) return null;
            return client.post().uri("/predict").contentType(MediaType.APPLICATION_JSON)
                    .body(requestBody(routeId, in)).retrieve().body(JsonNode.class);
        });
        if (res == null) return none();   // AI 가 모르는 노선이거나 호출 실패 (실패는 callWithRetry 가 경고를 남긴다)
        long ms = System.currentTimeMillis() - started;
        if (!res.path("predictable").asBoolean(false) || !res.hasNonNull("predictedSeats")) {
            log.info("[AI예측] {}번 차량 {} | 순번 {}->{} | 현재 {}석 -> 예측 없음 ({}) {}ms", in.routeNumber(), in.vehicleId(),
                    in.currentStopSeq(), in.targetStopSeq(), in.currentSeat(), res.path("reason").asText("사유 없음"), ms);
            return none();
        }
        // 콘솔에서 실제로 AI 가 계산하고 있는지 확인하는 한 줄. 모델: ml·ml_rule_floor = 3단계, demand = 2단계
        log.info("[AI예측] {}번 차량 {} | 순번 {}->{} | 현재 {}석 -> 예측 {}석 | 모델 {} 신뢰도 {} | {}ms", in.routeNumber(), in.vehicleId(),
                in.currentStopSeq(), in.targetStopSeq(), in.currentSeat(), res.path("predictedSeats").asInt(),
                res.path("model").path("used").asText("?"), res.path("confidence").asText("?"), ms);
        return new PredictionResult(res.path("predictedSeats").asInt(), confidenceOf(res.path("confidence").asText("")), VERSION);
    }

    /** POST /predict 본문. 값이 없는 선택 항목은 보내지 않는다 (when 을 생략하면 AI 서버가 현재 시각을 쓴다) */
    public static Map<String, Object> requestBody(long routeId, PredictionInput in) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("routeId", routeId);
        body.put("currentSeq", in.currentStopSeq());
        body.put("currentSeats", in.currentSeat());
        body.put("targetSeq", in.targetStopSeq());
        if (in.aheadSeq() != null) body.put("aheadSeq", in.aheadSeq());
        if (in.behindSeq() != null) body.put("behindSeq", in.behindSeq());
        if (in.doubleDecker()) body.put("lowPlate", 2);   // AI 서버 규약: lowPlate 2 = 2층버스(70석)
        Long vehId = parseId(in.vehicleId());             // AI 서버가 좌석 로그로 아는 차량이면 그 차량의 좌석 수를 쓴다
        if (vehId != null) body.put("vehId", vehId);
        return body;
    }

    /** GET /routes — AI 서버가 예측할 수 있는 노선 목록 */
    private Set<String> fetchSupportedRoutes() {
        JsonNode arr = client.get().uri("/routes").retrieve().body(JsonNode.class);
        Set<String> ids = new HashSet<>();
        if (arr != null) arr.forEach(n -> ids.add(n.path("routeId").asText()));
        log.info("좌석 예측 AI 연결됨: 예측 가능 노선 {}개", ids.size());
        return ids;
    }

    /** 실패하면 한 번 더 시도하고, 또 실패하면 retry-seconds 동안 호출을 막는다. 실패 시 null */
    private JsonNode callWithRetry(Supplier<JsonNode> call) {
        for (int attempt = 1; attempt <= 2; attempt++) {
            try {
                return call.get();
            } catch (Exception e) {
                if (attempt == 2) {
                    blockedUntil = System.currentTimeMillis() + retryMillis;
                    log.warn("좌석 예측 AI 호출 실패 — {}초 동안 예측 없이 내려줍니다: {}", retryMillis / 1000, e.toString());
                }
            }
        }
        return null;
    }

    /** 숫자로 된 ID(노선·차량)만 AI 서버에 보낼 수 있다. 아니면 null */
    private static Long parseId(String id) {
        try {
            return Long.valueOf(id);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /** AI 서버의 신뢰도 등급(high/medium/low/none) → 0~1. 등급별 값은 임의로 정한 것 (추정) */
    static double confidenceOf(String level) {
        return switch (level) {
            case "high" -> 0.9;
            case "medium" -> 0.6;
            case "low" -> 0.3;
            default -> 0.0;
        };
    }

    private PredictionResult none() {
        return new PredictionResult(null, 0.0, VERSION);
    }

    @Override
    public List<HourlySeat> hourly(String routeId, String stopId) {
        return dummy.hourly(routeId, stopId);
    }

    @Override
    public String modelVersion() {
        return VERSION;
    }
}
