package com.tdy.domain.prediction.dto;

/**
 * 좌석 예측 결과 (FR-05). confidence 는 0~1.
 */
public record PredictionResult(Integer predictedSeat, double confidence, String modelVersion) {
}
