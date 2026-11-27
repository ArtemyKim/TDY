package com.tdy.domain.bus.dto;

import java.util.List;

/**
 * 도착정보 API 가 준 "정류장 하나 · 노선 하나" 의 도착 예정 차량 (EI-03, EI-06). 공공데이터가 앞의 2대까지만 준다.
 * 정류장 순번 × 고정 시간으로 계산하던 값을 대신한다 — arrivalSec 은 API 가 준 값 그대로다.
 * vehicles 가 비어 있으면 호출은 성공했지만 접근 중인 차가 없는 것 (출발 대기·운행 종료).
 */
public record StopArrival(String stopId, String routeId, Integer stopSeq, List<Vehicle> vehicles) {

    /**
     * @param arrivalSec    도착 예정까지 남은 초 (API 값)
     * @param stopsBefore   몇 번째 전 정류장에 있는지
     * @param whereStopName 차량이 지금 있는 정류장 이름
     * @param remainSeat    잔여 좌석 (좌석 정보를 주는 노선 유형만, 그 외 null)
     * @param congestion    여유 | 보통 | 혼잡 (정보 없으면 null)
     */
    public record Vehicle(String vehicleId, String plateNo, int arrivalSec, Integer stopsBefore, String whereStopName,
                          Integer remainSeat, String congestion, boolean lowFloor, boolean doubleDecker) {
    }
}
