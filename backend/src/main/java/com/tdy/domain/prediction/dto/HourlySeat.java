package com.tdy.domain.prediction.dto;

/**
 * 시간대별 예상 좌석 한 칸 (API.md §4 /predictions/hourly). level = 여유 | 보통 | 혼잡.
 */
public record HourlySeat(int hour, int avgSeat, String level) {
}
