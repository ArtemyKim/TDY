package com.tdy.infra.push;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 안드로이드 앱의 잠금화면 루틴 카드 한 장 (FR-07, API.md §10 "CARD"). 웹의 알림·위젯 화면(NotificationView)과 같은 내용이다.
 * 앱은 이 값만으로 알림 카드를 그린다 — 서버에 다시 묻지 않는다.
 *   stage      : 1 출발 전("n분 내 출발하세요") · 2 출발~탑승("n분 뒤 버스가 도착해요") · 3 탑승 시각 후("타셨나요?") · 0 카드 내리기
 *   departAt   : 집에서 나가야 하는 시각 (epoch ms) — 앱이 남은 분을 계산한다
 *   arriveAt   : 대상 버스(열차)가 승차 정류장에 오는 시각 (epoch ms)
 *   number     : 노선 번호. 지하철로 시작하는 경로면 null 이고 summary(경로 요약)를 대신 보여 준다
 *   color      : 노선 배지 색 (#RRGGBB, 프론트 utils/format.js routeColor 와 같은 규칙)
 *   express    : 광역버스 — 좌석(seatNow/seatPred)을 보여 준다. 아니면 혼잡도(crowd)
 *   stops      : 노선 띠에 그릴 정류장 이름 — 승차 정류장과 그 앞 최대 3정거장 (마지막이 승차 정류장)
 *   stopsBefore: 버스가 승차 정류장에서 몇 정거장 전인지 (모르면 null — 버스 아이콘을 그리지 않는다)
 *   alert      : 소리·진동으로 알릴 순간인지 (출발 알림·탑승 확인). 아니면 조용히 내용만 바꾼다
 */
public record PushCard(long routineId, String name, int stage, long departAt, long arriveAt, String number, String color,
                       String summary, boolean express, Integer seatNow, Integer seatPred, String crowd,
                       List<String> stops, Integer stopsBefore, String boardName, boolean alert) {

    public static final String TYPE = "CARD";

    /** 카드 내리기 (오늘 루틴이 끝났을 때) */
    public static PushCard end(long routineId) {
        return new PushCard(routineId, null, 0, 0, 0, null, null, null, false, null, null, null, List.of(), null, null, false);
    }

    public PushCard withAlert(boolean on) {
        return new PushCard(routineId, name, stage, departAt, arriveAt, number, color, summary, express, seatNow, seatPred, crowd,
                stops, stopsBefore, boardName, on);
    }

    /** FCM data — 값은 전부 문자열이어야 하고, 모르는 값은 넣지 않는다. 누르면 url 화면(웹의 알림·위젯)으로 간다 */
    public Map<String, String> toData() {
        Map<String, String> d = new LinkedHashMap<>();
        d.put("type", TYPE);
        d.put("routineId", String.valueOf(routineId));
        d.put("url", "/notification/" + routineId);
        d.put("stage", String.valueOf(stage));
        if (stage == 0) return d;
        put(d, "name", name);
        d.put("departAt", String.valueOf(departAt));
        d.put("arriveAt", String.valueOf(arriveAt));
        put(d, "number", number);
        put(d, "color", color);
        put(d, "summary", summary);
        d.put("express", express ? "1" : "0");
        put(d, "seatNow", seatNow);
        put(d, "seatPred", seatPred);
        put(d, "crowd", crowd);
        if (stops != null && !stops.isEmpty()) d.put("stops", String.join("\n", stops));
        put(d, "stopsBefore", stopsBefore);
        put(d, "boardName", boardName);
        d.put("alert", alert ? "1" : "0");
        return d;
    }

    private static void put(Map<String, String> d, String key, Object v) {
        if (v != null && !String.valueOf(v).isBlank()) d.put(key, String.valueOf(v));
    }
}
