package com.tdy.routine;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

import com.tdy.domain.route.dto.Route;
import com.tdy.domain.route.dto.RouteStop;
import com.tdy.domain.routine.service.RoutineCardBuilder;
import com.tdy.global.common.TimeUtil;
import com.tdy.infra.push.FcmSender;
import com.tdy.infra.push.PushCard;

/** 잠금화면 루틴 카드의 순수 계산 테스트 (DB·실시간 없음) — 단계·배지 색·노선 띠·FCM 본문. API.md §10 "CARD" */
class RoutineCardBuilderTest {

    private static final LocalDate D = LocalDate.of(2026, 11, 3);

    private static ZonedDateTime at(int h, int m) {
        return ZonedDateTime.of(D, LocalTime.of(h, m), TimeUtil.SEOUL);
    }

    private static List<RouteStop> stops(String... names) {
        List<RouteStop> out = new ArrayList<>();
        for (int i = 0; i < names.length; i++) {
            RouteStop s = new RouteStop();
            s.setStopId("S" + (i + 1));
            s.setSeq(i + 1);
            s.setName(names[i]);
            out.add(s);
        }
        return out;
    }

    private static Route route(String type) {
        Route r = new Route();
        r.setType(type);
        return r;
    }

    @Test
    void 단계는_출발_시각과_도착_시각으로_나뉜다() {
        ZonedDateTime depart = at(8, 25), arrive = at(8, 30);
        assertEquals(1, RoutineCardBuilder.stageOf("WIDGET", at(8, 15), depart, arrive));
        assertEquals(1, RoutineCardBuilder.stageOf("ALARM_SENT", at(8, 24), depart, arrive));
        assertEquals(2, RoutineCardBuilder.stageOf("ALARM_SENT", at(8, 25), depart, arrive)); // 출발 시각이 되면 ②
        assertEquals(3, RoutineCardBuilder.stageOf("ARRIVING", at(8, 30), depart, arrive));   // 도착 시각이 되면 ③
    }

    @Test
    void 사용자가_출발했다고_하거나_탑승_확인을_보냈으면_시각보다_먼저_넘어간다() {
        ZonedDateTime depart = at(8, 25), arrive = at(8, 30);
        assertEquals(2, RoutineCardBuilder.stageOf("DEPARTED", at(8, 20), depart, arrive));
        assertEquals(3, RoutineCardBuilder.stageOf("BOARDING_CHECK", at(8, 29), depart, arrive));
    }

    @Test
    void 배지_색은_프론트와_같은_규칙() {
        assertEquals("#E8352B", RoutineCardBuilder.colorOf(route("광역직행")));
        assertEquals("#3D5BAB", RoutineCardBuilder.colorOf(route("간선")));
        assertEquals("#3CB44B", RoutineCardBuilder.colorOf(route("지선")));
        assertEquals("#F2B705", RoutineCardBuilder.colorOf(route("순환")));
        assertEquals("#3D5BAB", RoutineCardBuilder.colorOf(route(null)));
    }

    @Test
    void 노선_띠는_승차_정류장과_앞_세_정거장() {
        List<RouteStop> all = stops("기점", "장릉입구", "김포4차", "조리미입구", "풍무역", "다음");
        assertEquals(List.of("장릉입구", "김포4차", "조리미입구", "풍무역"), RoutineCardBuilder.stripNames(all, "S5", null, "풍무역"));
        // 승차 정류장이 기점 근처면 있는 만큼만
        assertEquals(List.of("기점", "장릉입구"), RoutineCardBuilder.stripNames(all, "S2", null, "장릉입구"));
        // 정류장 ID 로 못 찾으면 노선 내 순번으로
        assertEquals(List.of("기점", "장릉입구", "김포4차"), RoutineCardBuilder.stripNames(all, "없는ID", 3, "김포4차"));
        // 둘 다 못 찾으면 승차 정류장 이름 하나만
        assertEquals(List.of("풍무역"), RoutineCardBuilder.stripNames(List.of(), "S5", 5, "풍무역"));
    }

    @Test
    void 카드는_data_만_담아_보내고_모르는_값은_빼며_전부_문자열() {
        PushCard card = new PushCard(3, "출근", 1, 1000L, 2000L, "1004", "#E8352B", "1004 외 1", true, 14, 4, null,
                List.of("장릉입구", "풍무역"), 5, "풍무역", true);
        @SuppressWarnings("unchecked")
        Map<String, Object> m = (Map<String, Object>) FcmSender.cardMessage("tok", card).get("message");
        assertFalse(m.containsKey("notification")); // notification 이 있으면 꺼진 앱에서는 시스템이 기본 모양으로 띄워 버린다
        @SuppressWarnings("unchecked")
        Map<String, String> data = (Map<String, String>) m.get("data");
        assertEquals("CARD", data.get("type"));
        assertEquals("/notification/3", data.get("url"));
        assertEquals("1", data.get("stage"));
        assertEquals("14", data.get("seatNow"));
        assertEquals("4", data.get("seatPred"));
        assertEquals("장릉입구\n풍무역", data.get("stops"));
        assertEquals("1", data.get("alert"));
        assertFalse(data.containsKey("crowd"));
    }

    @Test
    void 카드_내리기는_단계_0_과_루틴만() {
        Map<String, String> data = PushCard.end(7).toData();
        assertEquals("0", data.get("stage"));
        assertEquals("7", data.get("routineId"));
        assertTrue(data.size() <= 4);
        // 내리기는 한 번만 보내므로 폰이 잠깐 꺼져 있어도 나중에 받게 오래 둔다 (갱신은 2분)
        assertEquals("3600s", ttl(FcmSender.cardMessage("tok", PushCard.end(7))));
        assertEquals("120s", ttl(FcmSender.cardMessage("tok", new PushCard(7, "출근", 1, 1L, 2L, null, null, null, false, null, null, null, List.of(), null, null, false))));
    }

    @SuppressWarnings("unchecked")
    private static String ttl(Map<String, Object> body) {
        return ((Map<String, Map<String, String>>) body.get("message")).get("android").get("ttl");
    }
}
