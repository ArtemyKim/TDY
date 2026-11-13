package com.tdy.domain.bus.dto;

import java.util.List;

/**
 * 정류장 기준 도착 예정 버스 한 건 (API.md §3 Arrival). FR-04, FR-05, FR-07.
 * - 표시: "3분 후 도착 (2정거장 전 · 장릉입구)" = arrivalSec / stopsBefore / whereStopName
 * - nextArrivalSec: 같은 노선 다음 차 (실시간 2번째 차, 없으면 배차 간격 추정), 모르면 null
 * - typeGroup LOCAL 은 remainSeat/predictedSeat 대신 congestion 만
 * - capacity: 그 차량의 총 좌석 수 (Bus.capacity — 경기 API 차종 기준, 모르면 45). 화면은 "현재 33/45석" 으로 보여준다. warn = predictedSeat ≤ 3 (만석 임박) → alternatives 최대 2개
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
        int capacity,
        boolean warn,
        List<ArrivalAlternative> alternatives,
        String status) {         // ARRIVING(접근 중) | DEPOT(이 정류장이 기점 근처 — 차고지 출발 대기) | NO_BUS(접근 중인 차 없음)

    /** 광역버스 기본 정원 (차종을 모를 때, API.md §3) */
    public static final int CAPACITY = Bus.DEFAULT_CAPACITY;
    /** 만석 임박 기준 (예측 좌석 ≤ 3) */
    public static final int WARN_SEAT = 3;

    public static boolean warnOf(Integer predictedSeat) {
        return predictedSeat != null && predictedSeat <= WARN_SEAT;
    }

    /** 접근 중인 차가 없는 노선용 자리표시 — 노선 자체는 보여 주고 도착정보만 "없음" */
    public static Arrival noBus(String routeId, String number, String type, String typeGroup, String destination, boolean depot) {
        return new Arrival(routeId, number, type, typeGroup, destination, null, null, null, null, null, null,
                null, null, null, CAPACITY, false, List.of(), depot ? "DEPOT" : "NO_BUS");
    }

    public Arrival withNextArrivalSec(Integer next) {
        return new Arrival(routeId, number, type, typeGroup, destination, vehicleId, stopsBefore, whereStopName, arrivalSec,
                arrivalAt, next, remainSeat, predictedSeat, congestion, capacity, warn, alternatives, status);
    }

    public Arrival withAlternatives(List<ArrivalAlternative> alts) {
        return new Arrival(routeId, number, type, typeGroup, destination, vehicleId, stopsBefore, whereStopName, arrivalSec,
                arrivalAt, nextArrivalSec, remainSeat, predictedSeat, congestion, capacity, warn, alts, status);
    }
}
