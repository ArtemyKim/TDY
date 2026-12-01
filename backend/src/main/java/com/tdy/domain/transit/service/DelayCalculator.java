package com.tdy.domain.transit.service;

import java.time.ZonedDateTime;
import java.util.List;
import java.util.function.ToIntFunction;

import com.tdy.domain.incident.model.IncidentImpact;
import com.tdy.domain.transit.dto.Itinerary;
import com.tdy.domain.transit.dto.Leg;
import com.tdy.domain.transit.dto.LegRoute;

/**
 * 이례상황 때문에 경로가 얼마나 더 걸리는지 (FR-11). 순수 계산 — DB·네트워크 없음.
 *
 * 규칙
 *  - 버스 구간에만 적용한다 (도보·지하철은 그대로). 구간의 대표 노선(화면에 보이는 버스) 기준
 *  - 구간 시간을 정류장 수로 고르게 나누고, 정류장마다 그 정류장이 영향 구간(IncidentImpact 의 순번 범위)에 들어가는지 본다
 *    (정류장 간격이 고르지 않으면 실제와 조금 다르다 — 거리가 아니라 정류장 개수 기준 근사)
 *  - 이례상황 시간이 그 버스 구간을 지나는 시간대와 겹칠 때만
 *  - 통제 수준이 없는 이례상황(TOPIS·인파)은 계산하지 않는다
 *  - 한 정류장에 여러 이례상황이 겹치면 가장 크게 느려지는 것 하나만
 *  - "p% 느려짐" = 속도가 p% 줄어듦 → 그 부분의 시간이 1/(1−p) 배. 50% 면 2배
 *    (예: 20분 구간의 절반이 50% 느려지면 10분 + 20분 = 30분 → 추가 10분)
 */
public final class DelayCalculator {

    private DelayCalculator() {}

    /** p% 느려질 때 시간이 늘어나는 비율 p/(1−p): 10 → 0.11, 30 → 0.43, 50 → 1.0. 100 에 가까우면 끝없이 커지므로 95 로 막는다 */
    static double extraRatio(int pct) {
        if (pct <= 0) return 0;
        int p = Math.min(pct, 95);
        return p / (100.0 - p);
    }

    /**
     * @param departAt  경로 출발 시각 (구간별 통과 시간대를 여기서부터 차례로 잡는다)
     * @param slowPctOf 통제 수준(Incident.CONTROL_*) → 느려지는 정도(%)
     * @return 추가로 걸리는 시간(분, 반올림). 없으면 0
     */
    public static int delayMin(Itinerary it, List<IncidentImpact> impacts, ZonedDateTime departAt, ToIntFunction<String> slowPctOf) {
        if (it == null || it.legs() == null || impacts == null || impacts.isEmpty()) return 0;
        double extra = 0;
        ZonedDateTime t = departAt;
        for (Leg l : it.legs()) {
            ZonedDateTime from = t, to = t.plusMinutes(l.min());
            t = to;
            if (!l.isBus()) continue;
            LegRoute r = l.representative();
            if (r == null || r.routeId() == null || r.fromSeq() == null || r.toSeq() == null) continue;
            int lo = Math.min(r.fromSeq(), r.toSeq()), hi = Math.max(r.fromSeq(), r.toSeq());
            double perStop = (double) l.min() / (hi - lo + 1);
            for (int seq = lo; seq <= hi; seq++) {
                int pct = 0;
                for (IncidentImpact i : impacts) {
                    if (i.getControlLevel() == null || !r.routeId().equals(i.getRouteId())) continue;
                    if (!i.overlaps(seq, seq) || !i.overlapsTime(from, to)) continue;
                    pct = Math.max(pct, slowPctOf.applyAsInt(i.getControlLevel()));
                }
                extra += perStop * extraRatio(pct);
            }
        }
        return (int) Math.round(extra);
    }
}
