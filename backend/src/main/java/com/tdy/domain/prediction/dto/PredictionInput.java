package com.tdy.domain.prediction.dto;

import java.util.List;

import com.tdy.domain.bus.dto.Bus;

/**
 * 좌석 예측 입력 (FR-05). 현재 좌석·현재 정류장 순번·목표 정류장 순번·시각 정보를 모델에 넘긴다.
 * aheadSeq/behindSeq 는 같은 노선 바로 앞차·뒤차의 정류장 순번(없으면 null) — 앞차와 간격이 벌어진 버스에 승객이 몰리는 효과를 모델이 반영한다.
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
        boolean holiday,
        Integer aheadSeq,
        Integer behindSeq,
        boolean doubleDecker) {

    /** 같은 노선 차량들 중 이 순번보다 앞서 가는 가장 가까운 차의 순번. 없으면 null */
    public static Integer aheadOf(List<Bus> buses, int seq) {
        return buses.stream().map(Bus::stopSeq).filter(s -> s != null && s > seq)
                .min(Integer::compare).orElse(null);
    }

    /** 같은 노선 차량들 중 이 순번보다 뒤에 오는 가장 가까운 차의 순번. 없으면 null */
    public static Integer behindOf(List<Bus> buses, int seq) {
        return buses.stream().map(Bus::stopSeq).filter(s -> s != null && s < seq)
                .max(Integer::compare).orElse(null);
    }

    public int stopsRemaining() {
        return Math.max(0, targetStopSeq - currentStopSeq);
    }
}
