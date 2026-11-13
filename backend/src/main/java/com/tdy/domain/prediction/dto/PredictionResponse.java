package com.tdy.domain.prediction.dto;

/** GET /predictions 응답 (API.md §4). */
public record PredictionResponse(String vehicleId, Integer currentSeat, Integer predictedSeat, double confidence,
                                 String modelVersion, String predictedAt) {
}
