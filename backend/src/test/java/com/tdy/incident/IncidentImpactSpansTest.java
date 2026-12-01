package com.tdy.incident;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;

import com.tdy.domain.incident.model.Geometry;
import com.tdy.domain.incident.service.IncidentImpactService;
import com.tdy.domain.route.dto.RouteStop;

/** 이례상황 영향 구간 계산 테스트 (DB 없음, FR-11) — 노선이 범위를 지나는 곳마다 구간이 따로 나오는지 */
class IncidentImpactSpansTest {

    private static final double LAT = 37.63;
    private static final double LNG0 = 127.06;
    private static final double STEP = 0.005; // 경도 0.005 ≈ 440m (정류장 간격)

    private static RouteStop stop(int seq, double lng) {
        RouteStop s = new RouteStop();
        s.setSeq(seq);
        s.setLat(LAT);
        s.setLng(lng);
        return s;
    }

    /** 동쪽으로 10정거장 갔다가 같은 길로 돌아오는 노선: 1번과 21번이 같은 자리 (1132 같은 순환형) */
    private static List<RouteStop> loop() {
        List<RouteStop> stops = new ArrayList<>();
        for (int i = 0; i <= 10; i++) stops.add(stop(i + 1, LNG0 + STEP * i));
        for (int i = 9; i >= 0; i--) stops.add(stop(21 - i, LNG0 + STEP * i));
        return stops;
    }

    @Test
    void 기점과_종점이_같은_노선은_양끝_두_구간으로_나뉜다() {
        // 기점 바로 옆 반경 300m — 예전엔 [1, 21] (노선 전체) 한 구간이 나왔다
        List<int[]> spans = IncidentImpactService.affectedSpans(Geometry.point(LAT, LNG0, 300), loop(), List.of());
        assertEquals(2, spans.size());
        assertArrayEquals(new int[] { 1, 2 }, spans.get(0));
        assertArrayEquals(new int[] { 20, 21 }, spans.get(1));
    }

    @Test
    void 한_번만_지나면_구간_하나() {
        // 반환점(11번) 근처 — 가는 길과 오는 길이 순번으로 이어져 있다
        List<int[]> spans = IncidentImpactService.affectedSpans(Geometry.point(LAT, LNG0 + STEP * 10, 300), loop(), List.of());
        assertEquals(1, spans.size());
        assertArrayEquals(new int[] { 10, 12 }, spans.get(0));
    }

    @Test
    void 범위_밖이면_빈_목록() {
        assertTrue(IncidentImpactService.affectedSpans(Geometry.point(LAT + 0.1, LNG0, 300), loop(), List.of()).isEmpty());
    }
}
