package com.tdy.domain.prediction.dto;

/**
 * 좌석 예측 입력 (FR-05). 현재 좌석·현재 정류장 순번·목표 정류장 순번·시각 정보를 모델에 넘긴다.
 */
public record PredictionInput(
        String routeId,
        String routeNumber,
        String vehicleId,
        Integer currentSeat,
        int currentStopSeq,
        int targetStopSeq,
        int hour,
        int weekday,        // 1=월 ... 7=일
        boolean holiday) {

    public int stopsRemaining() {
        return Math.max(0, targetStopSeq - currentStopSeq);
    }
}
