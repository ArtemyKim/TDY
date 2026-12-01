package com.tdy.transit;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.time.ZonedDateTime;
import java.util.List;
import java.util.function.ToIntFunction;

import org.junit.jupiter.api.Test;

import com.tdy.domain.incident.model.Incident;
import com.tdy.domain.incident.model.IncidentImpact;
import com.tdy.domain.incident.model.StopRef;
import com.tdy.domain.transit.dto.Itinerary;
import com.tdy.domain.transit.dto.Leg;
import com.tdy.domain.transit.dto.LegRoute;
import com.tdy.domain.transit.service.DelayCalculator;
import com.tdy.global.common.TimeUtil;

/** 이례상황으로 더 걸리는 시간 계산 (DelayCalculator) — 네트워크·DB 없음 */
class DelayCalculatorTest {

    private static final ToIntFunction<String> PCT = level -> switch (level) {
        case Incident.CONTROL_FULL -> 50; case Incident.CONTROL_PARTIAL -> 30; case Incident.CONTROL_NONE -> 10; default -> 0;
    };

    private static ZonedDateTime at(int h, int m) {
        return ZonedDateTime.of(2026, 12, 1, h, m, 0, 0, TimeUtil.SEOUL);
    }

    /** 도보 5분 → R1 버스 20분(순번 11~20, 정류장 10개) → 도보 5분. 09:00 출발이면 버스는 09:05~09:25 */
    private static Itinerary busTrip() {
        LegRoute r1 = new LegRoute("R1", "1004", "광역", "EXPRESS", null, "S11", "S20", 11, 20, null, null);
        return new Itinerary("i1", 30, 10000, null, 0, 2800, null, "BUS", null, List.of(
                Leg.walk(5, 300, null, null, List.of()),
                Leg.bus(20, 9000, null, null, 9, List.of(), List.of(r1)),
                Leg.walk(5, 300, null, null, List.of())));
    }

    private static IncidentImpact impact(String routeId, int fromSeq, int toSeq, String level, ZonedDateTime from, ZonedDateTime to) {
        IncidentImpact i = new IncidentImpact();
        i.setRouteId(routeId);
        i.setFromStop(new StopRef("a", "A", fromSeq));
        i.setToStop(new StopRef("b", "B", toSeq));
        i.setControlLevel(level);
        i.setStartsAt(from.toOffsetDateTime());
        i.setEndsAt(to.toOffsetDateTime());
        return i;
    }

    private static int delay(IncidentImpact... impacts) {
        return DelayCalculator.delayMin(busTrip(), List.of(impacts), at(9, 0), PCT);
    }

    @Test
    void 구간의_절반이_전면통제면_그_절반의_시간이_2배() {
        // 20분 중 절반(정류장 5개 = 10분)이 50% 느려짐 → 10분이 20분 → 추가 10분
        assertEquals(10, delay(impact("R1", 16, 20, Incident.CONTROL_FULL, at(8, 0), at(12, 0))));
    }

    @Test
    void 통제_수준에_따라_늘어나는_시간이_다르다() {
        // 구간 전체(20분): n차선 30% → 20 × 0.3/0.7 ≈ 9분, 통제 없음 10% → 20 × 0.1/0.9 ≈ 2분
        assertEquals(9, delay(impact("R1", 1, 99, Incident.CONTROL_PARTIAL, at(8, 0), at(12, 0))));
        assertEquals(2, delay(impact("R1", 1, 99, Incident.CONTROL_NONE, at(8, 0), at(12, 0))));
    }

    @Test
    void 겹치면_큰_값_하나만() {
        // 같은 5정류장에 n차선(30%)과 전면통제(50%)가 겹침 → 전면통제만: 10분
        assertEquals(10, delay(
                impact("R1", 16, 20, Incident.CONTROL_PARTIAL, at(8, 0), at(12, 0)),
                impact("R1", 16, 20, Incident.CONTROL_FULL, at(8, 0), at(12, 0))));
    }

    @Test
    void 시간대나_구간이_안_겹치면_0() {
        assertEquals(0, delay(impact("R1", 16, 20, Incident.CONTROL_FULL, at(15, 0), at(18, 0)))); // 버스는 09:05~09:25
        assertEquals(0, delay(impact("R1", 30, 40, Incident.CONTROL_FULL, at(8, 0), at(12, 0))));  // 내가 타는 구간 밖
        assertEquals(0, delay(impact("R2", 16, 20, Incident.CONTROL_FULL, at(8, 0), at(12, 0))));  // 다른 노선
    }

    @Test
    void 통제_수준이_없는_이례상황은_계산하지_않는다() {
        assertEquals(0, delay(impact("R1", 16, 20, null, at(8, 0), at(12, 0)))); // TOPIS 사고·공사, 인파
    }
}
