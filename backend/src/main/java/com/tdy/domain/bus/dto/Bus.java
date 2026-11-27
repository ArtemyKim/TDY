package com.tdy.domain.bus.dto;

/**
 * 실시간 버스 한 대 (API.md §3 Bus). FR-01, FR-04.
 * remainSeat/congestion 은 좌석 정보가 없는 노선이면 null.
 * doubleDecker 는 2층버스 여부 — 경기도 버스위치 API 의 차종(plateType 4). 좌석 예측 모델이 좌석 수를 정할 때만 쓴다.
 * (총 좌석 수는 API 가 차량별로 주지 않아 화면에 표시하지 않는다)
 */
public record Bus(
        String vehicleId,
        String plateNo,
        Double lat,
        Double lng,
        Integer stopSeq,
        String stopId,
        Integer remainSeat,
        String congestion,
        Boolean lowFloor,
        boolean doubleDecker) {

    /** 잔여 좌석 수로 혼잡도 문구를 만든다 (여유/보통/혼잡). */
    public static String congestionOf(Integer seat) {
        if (seat == null) return null;
        if (seat >= 15) return "여유";
        if (seat >= 5) return "보통";
        return "혼잡";
    }
}
