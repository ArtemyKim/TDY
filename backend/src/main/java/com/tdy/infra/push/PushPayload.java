package com.tdy.infra.push;

/**
 * 푸시 알림 payload (API.md §10). type = DEPART | BOARDING_CHECK | INCIDENT | SCHEDULE_PRE | SCHEDULE_DEPART | TEST.
 * 루틴 알림은 url = /notification/{routineId}, 일정 알림은 routineId 없이 url = /schedules/{id}/map (경로가 없으면 /schedules)
 */
public record PushPayload(String type, String title, String body, Long routineId, String url) {

    private static String urlOf(long routineId) {
        return "/notification/" + routineId;
    }

    public static PushPayload depart(long routineId, String title, String body) {
        return new PushPayload("DEPART", title, body, routineId, urlOf(routineId));
    }

    public static PushPayload boardingCheck(long routineId, String title, String body) {
        return new PushPayload("BOARDING_CHECK", title, body, routineId, urlOf(routineId));
    }

    public static PushPayload incident(long routineId, String title, String body) {
        return new PushPayload("INCIDENT", title, body, routineId, urlOf(routineId));
    }

    /** 스케줄러 일정 알림. type = SCHEDULE_PRE(미리 알림) | SCHEDULE_DEPART(출발 알림). 누르면 url(일정 지도 또는 스케줄러)로 간다 */
    public static PushPayload schedule(String type, String title, String body, String url) {
        return new PushPayload(type, title, body, null, url);
    }

    public static PushPayload test() {
        return new PushPayload("TEST", "탈때야 테스트 알림", "푸시 알림이 정상 동작합니다.", null, "/");
    }
}
