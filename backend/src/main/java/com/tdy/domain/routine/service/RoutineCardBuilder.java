package com.tdy.domain.routine.service;

import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.List;

import org.springframework.stereotype.Component;

import com.tdy.domain.bus.dto.Arrival;
import com.tdy.domain.route.dto.Route;
import com.tdy.domain.route.dto.RouteStop;
import com.tdy.domain.route.mapper.RouteMapper;
import com.tdy.domain.routine.dto.Routine;
import com.tdy.domain.routine.dto.RoutineDaily;
import com.tdy.domain.routine.service.RoutineTargetResolver.ItineraryEstimate;
import com.tdy.domain.routine.service.RoutineTargetResolver.RouteEstimate;
import com.tdy.domain.routine.service.RoutineTargetResolver.RoutineTarget;
import com.tdy.domain.transit.dto.Leg;
import com.tdy.infra.push.PushCard;

/**
 * 안드로이드 앱 잠금화면 루틴 카드(PushCard)를 만든다 (FR-07, API.md §10 "CARD").
 * 웹의 알림·위젯 화면(frontend NotificationView.vue)과 같은 규칙이다 — 단계(stage), 좌석/혼잡도, 노선 띠(승차 정류장과 앞 3정거장).
 * 순수 계산(stageOf, colorOf, stripNames)은 DB 없이 호출할 수 있어 단위 테스트가 가능하다.
 */
@Component
public class RoutineCardBuilder {

    /** 노선 띠에 그리는 승차 정류장 앞 정거장 수 */
    private static final int STRIP_BEFORE = 3;

    private final RouteMapper routeMapper;

    public RoutineCardBuilder(RouteMapper routeMapper) {
        this.routeMapper = routeMapper;
    }

    /**
     * 지금 띄울 카드. 아직 띄울 때가 아니면(IDLE — 위젯 표시 시작 전) null, 오늘 루틴이 끝났으면(DONE) 카드 내리기(stage 0).
     */
    public PushCard build(Routine r, RoutineTarget t, RoutineDaily d, ZonedDateTime now) {
        String phase = RoutineService.phaseOf(r, t, d, now);
        if ("IDLE".equals(phase)) return null;
        if ("DONE".equals(phase)) return PushCard.end(r.getId());
        return card(r, t, stageOf(phase, now, t.departBy(), t.targetArrival()));
    }

    /** 비상 알림용 — 요일·위젯 시작 시각과 무관하게 지금 시각 기준의 카드를 만든다 */
    public PushCard buildNow(Routine r, RoutineTarget t, ZonedDateTime now) {
        return card(r, t, stageOf("", now, t.departBy(), t.targetArrival()));
    }

    /**
     * 카드 단계 (NotificationView.vue 의 stage 와 같은 규칙):
     *   3 = 탑승 확인 단계이거나 대상 도착 시각이 지남, 2 = 출발했거나 도착 임박이거나 출발 시각이 지남, 그 밖에는 1
     */
    public static int stageOf(String phase, ZonedDateTime now, ZonedDateTime departBy, ZonedDateTime arrival) {
        if ("BOARDING_CHECK".equals(phase) || !now.isBefore(arrival)) return 3;
        if ("DEPARTED".equals(phase) || "ARRIVING".equals(phase) || !now.isBefore(departBy)) return 2;
        return 1;
    }

    /** 노선 배지 색 — 프론트 utils/format.js 의 routeClass/ROUTE_COLORS 와 같은 규칙 (광역 빨강 · 순환 노랑 · 간선 파랑 · 지선 초록) */
    public static String colorOf(Route route) {
        String type = route.getType() == null ? "" : route.getType();
        if ("EXPRESS".equals(route.getTypeGroup())) return "#E8352B";
        if (type.contains("순환") || type.contains("따복")) return "#F2B705";
        if (type.contains("간선") || type.contains("심야")) return "#3D5BAB";
        if (type.contains("지선") || type.contains("일반") || type.contains("마을") || type.contains("농어촌")) return "#3CB44B";
        return "#3D5BAB";
    }

    /**
     * 노선 띠의 정류장 이름: 승차 정류장과 그 앞 최대 3정거장 (마지막이 승차 정류장).
     * 승차 정류장은 정류장 ID 로 찾고, 못 찾으면 노선 내 순번(fromSeq)으로 찾는다. 그래도 없으면 승차 정류장 이름 하나만.
     */
    public static List<String> stripNames(List<RouteStop> stops, String boardStopId, Integer fromSeq, String boardName) {
        int idx = -1;
        for (int i = 0; i < stops.size() && idx < 0; i++) {
            if (boardStopId != null && boardStopId.equals(stops.get(i).getStopId())) idx = i;
        }
        for (int i = 0; i < stops.size() && idx < 0; i++) {
            if (fromSeq != null && fromSeq.equals(stops.get(i).getSeq())) idx = i;
        }
        if (idx < 0) return List.of(boardName == null || boardName.isBlank() ? "승차 정류장" : boardName);
        List<String> names = new ArrayList<>();
        for (int i = Math.max(0, idx - STRIP_BEFORE); i <= idx; i++) names.add(stops.get(i).getName());
        return names;
    }

    private PushCard card(Routine r, RoutineTarget t, int stage) {
        ItineraryEstimate ie = t.target();
        RouteEstimate e = t.targetRoute(); // 지하철로 시작하는 경로면 null
        Leg first = ie == null ? null : ie.itinerary().firstTransitLeg();
        String boardName = first != null && first.from() != null ? first.from().name() : null;
        String boardStopId = first != null && first.from() != null ? first.from().stopId() : null;
        // 접근 중인 차가 있을 때만 좌석·위치를 싣는다 (없으면 자리표시 행이라 값이 비어 있다)
        Arrival live = e != null && e.live() != null && e.live().arrivalSec() != null ? e.live() : null;
        return new PushCard(r.getId(), r.getName(), stage,
                t.departBy().toInstant().toEpochMilli(), t.targetArrival().toInstant().toEpochMilli(),
                e != null ? e.route().getNumber() : null,
                e != null ? colorOf(e.route()) : null,
                ie != null ? ie.itinerary().getSummary() : null,
                e != null && "EXPRESS".equals(e.route().getTypeGroup()),
                live != null ? live.remainSeat() : null,
                live != null ? live.predictedSeat() : null,
                live != null ? live.congestion() : null,
                e != null ? stripNames(routeMapper.findStops(e.routeId()), boardStopId, e.fromSeq(), boardName) : List.of(),
                live != null ? live.stopsBefore() : null,
                boardName, false);
    }
}
