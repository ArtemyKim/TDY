package com.tdy.domain.bus.dto;

import java.util.List;

/**
 * 정류장 기준 도착 예정 버스 한 건 (API.md §3 Arrival). FR-04, FR-05, FR-07.
 * - 표시: "3분 후 도착 (2정거장 전 · 장릉입구)" = arrivalSec / stopsBefore / whereStopName
 * - arrivalSec: 도착정보 API 가 준 값 (정류장 수로 계산하지 않는다)
 * - nextArrivalSec: 같은 노선 다음 차 (도착정보 API 의 2번째 차), 없으면 null
 * - typeGroup LOCAL 은 remainSeat/predictedSeat 대신 congestion 만
 * - warn = predictedSeat ≤ 3 (만석 임박) → alternatives 최대 2개
 */
public record Arrival(
        String routeId,
        String number,
        String type,
        String typeGroup,
        String destination,
        String vehicleId,
        Integer stopsBefore,
        String whereStopName,
        Integer arrivalSec,
        String arrivalAt,
        Integer nextArrivalSec,
        Integer remainSeat,
        Integer predictedSeat,
        String congestion,
        boolean warn,
        List<ArrivalAlternative> alternatives,
        String status,           // ARRIVING(접근 중) | DEPOT(이 정류장이 기점 근처 — 차고지 출발 대기) | NO_BUS(접근 중인 차 없음)
                                 // | NO_INFO(도착정보 API 응답에 이 노선이 없음) | CALL_FAILED(도착정보 API 호출 실패)
        String failReason) {     // CALL_FAILED 일 때만: QUOTA_EXCEEDED(한도 초과) | KEY_NOT_REGISTERED(미등록 키) | API_ERROR

    /** 만석 임박 기준 (예측 좌석 ≤ 3) */
    public static final int WARN_SEAT = 3;

    public static boolean warnOf(Integer predictedSeat) {
        return predictedSeat != null && predictedSeat <= WARN_SEAT;
    }

    /** 접근 중인 차가 없는 노선용 자리표시 — 노선 자체는 보여 주고 도착정보만 "없음" */
    public static Arrival noBus(String routeId, String number, String type, String typeGroup, String destination, boolean depot) {
        return new Arrival(routeId, number, type, typeGroup, destination, null, null, null, null, null, null,
                null, null, null, false, List.of(), depot ? "DEPOT" : "NO_BUS", null);
    }

    /** 도착 정보를 얻지 못한 노선용 자리표시 — 다른 값으로 대신 계산하지 않고 그대로 알린다 (status NO_INFO | CALL_FAILED) */
    public static Arrival noInfo(String routeId, String number, String type, String typeGroup, String destination,
                                 String status, String failReason) {
        return new Arrival(routeId, number, type, typeGroup, destination, null, null, null, null, null, null,
                null, null, null, false, List.of(), status, failReason);
    }

    public Arrival withNextArrivalSec(Integer next) {
        return new Arrival(routeId, number, type, typeGroup, destination, vehicleId, stopsBefore, whereStopName, arrivalSec,
                arrivalAt, next, remainSeat, predictedSeat, congestion, warn, alternatives, status, failReason);
    }

    public Arrival withAlternatives(List<ArrivalAlternative> alts) {
        return new Arrival(routeId, number, type, typeGroup, destination, vehicleId, stopsBefore, whereStopName, arrivalSec,
                arrivalAt, nextArrivalSec, remainSeat, predictedSeat, congestion, warn, alts, status, failReason);
    }
}
