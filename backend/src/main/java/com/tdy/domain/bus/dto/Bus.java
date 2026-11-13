package com.tdy.domain.bus.dto;

/**
 * 실시간 버스 한 대 (API.md §3 Bus). FR-01, FR-04.
 * remainSeat/congestion 은 좌석 정보가 없는 노선이면 null.
 * capacity 는 총 좌석 수("33/45석" 표시용) — 경기도 버스위치 API 의 차종(plateType)으로 정하고, 모르면 광역버스 기본 45.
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
        Integer capacity) {

    /** 광역(직행좌석) 버스 표준 정원. 차종을 모를 때 쓴다 */
    public static final int DEFAULT_CAPACITY = 45;

    /**
     * 경기도 버스위치정보 v2 의 plateType(차종) → 총 좌석 수.
     *  1 소형 / 2 중형 / 3 대형 / 4 2층버스, 0·없음 = 모름.
     *  대형 광역버스는 보통 41~45석이라 45, 2층버스는 70석 안팎이라 70 으로 둔다 (정확한 대수별 좌석 수는 API 가 주지 않음)
     */
    public static int capacityOfPlateType(Integer plateType) {
        if (plateType == null) return DEFAULT_CAPACITY;
        return switch (plateType) {
            case 1 -> 15;
            case 2 -> 29;
            case 4 -> 70;
            default -> DEFAULT_CAPACITY;
        };
    }

    /** 잔여 좌석 수로 혼잡도 문구를 만든다 (여유/보통/혼잡). */
    public static String congestionOf(Integer seat) {
        if (seat == null) return null;
        if (seat >= 15) return "여유";
        if (seat >= 5) return "보통";
        return "혼잡";
    }
}
