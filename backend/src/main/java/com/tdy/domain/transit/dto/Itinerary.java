package com.tdy.domain.transit.dto;

import java.util.List;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/**
 * 대중교통 경로 하나 (API.md §7 Itinerary). FR-02, FR-06 실패 시 대안 안내, 루틴 스냅샷.
 *  - firstMode: 첫 대중교통 구간의 mode (BUS | SUBWAY). 목록은 BUS 먼저, SUBWAY 시작은 뒤로 (임시 — 지하철은 시간표 기반)
 *  - fare: 요금(원). 카카오가 min/max 로 주면 fare=min, fareMax=max
 *  - tag = 최소 환승 | 좌석 여유 | 지하철 환승 | null (TransitService 가 부여), arriveAt = 출발 시각 + totalMin (ISO)
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record Itinerary(String id, int totalMin, int distanceM, String arriveAt, int transfers, int fare, Integer fareMax,
                        String firstMode, String tag, List<Leg> legs) {

    public Itinerary withTag(String t) {
        return new Itinerary(id, totalMin, distanceM, arriveAt, transfers, fare, fareMax, firstMode, t, legs);
    }

    public Itinerary withLegs(List<Leg> l) {
        return new Itinerary(id, totalMin, distanceM, arriveAt, transfers, fare, fareMax, firstModeOf(l), tag, l);
    }

    public Itinerary withArriveAt(String at) {
        return new Itinerary(id, totalMin, distanceM, at, transfers, fare, fareMax, firstMode, tag, legs);
    }

    public Itinerary withId(String newId) {
        return new Itinerary(newId, totalMin, distanceM, arriveAt, transfers, fare, fareMax, firstMode, tag, legs);
    }

    /** 첫 대중교통 구간 (없으면 null) */
    public Leg firstTransitLeg() {
        for (Leg l : legs) if (l.isTransit()) return l;
        return null;
    }

    /** 마지막 대중교통 구간 (없으면 null) — 하차 알림 기준 */
    public Leg lastTransitLeg() {
        Leg last = null;
        for (Leg l : legs) if (l.isTransit()) last = l;
        return last;
    }

    public static String firstModeOf(List<Leg> legs) {
        for (Leg l : legs) if (l.isTransit()) return l.mode();
        return "WALK";
    }

    /** BUS 구간 중 예측 좌석 최솟값 (좌석 여유 태그 판단). 없으면 null */
    public Integer minBusPredictedSeat() {
        Integer min = null;
        for (Leg l : legs) {
            if (l.isBus() && l.predictedSeat() != null && (min == null || l.predictedSeat() < min)) min = l.predictedSeat();
        }
        return min;
    }

    public boolean hasSubway() {
        return legs.stream().anyMatch(l -> "SUBWAY".equals(l.mode()));
    }

    /** 카드 요약: "1004 외 1 · 환승 0회" / "4호선 → 2호선 → 8641 외 2 · 환승 2회" */
    public String summary() {
        StringBuilder sb = new StringBuilder();
        for (Leg l : legs) {
            if (!l.isTransit()) continue;
            if (sb.length() > 0) sb.append(" → ");
            if (l.isBus()) {
                sb.append(l.number() == null ? "버스" : l.number());
                if (l.routes().size() > 1) sb.append(" 외 ").append(l.routes().size() - 1);
            } else {
                sb.append(l.line() == null ? "지하철" : l.line());
            }
        }
        return sb.append(" · 환승 ").append(transfers).append("회").toString();
    }
}
