package com.tdy.domain.prediction;

import java.util.List;

import com.tdy.domain.prediction.dto.HourlySeat;
import com.tdy.domain.prediction.dto.PredictionInput;
import com.tdy.domain.prediction.dto.PredictionResult;

/**
 * 좌석 예측 모델 인터페이스 (FR-05).
 * 현재 구현체는 com.tdy.infra.ml.DummySeatPredictor (resources/ml/dummy_model.json).
 * 실제 학습 모델로 바꿀 때는 이 인터페이스의 구현체(예: OnnxSeatPredictor)만 교체하면 된다.
 */
public interface SeatPredictor {

    /** 특정 버스가 목표 정류장에 도착할 때의 잔여 좌석 예측 */
    PredictionResult predict(PredictionInput in);

    /** 노선·정류장의 시간대별(05~23시) 평균 예상 좌석 곡선 */
    List<HourlySeat> hourly(String routeId, String stopId);

    /** /api/health 의 modelVersion */
    String modelVersion();
}
