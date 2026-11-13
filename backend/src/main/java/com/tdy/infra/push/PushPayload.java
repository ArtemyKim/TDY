package com.tdy.infra.push;

/**
 * 푸시 알림 payload (API.md §10). type = DEPART | BOARDING_CHECK | INCIDENT | TEST, url = /notification/{routineId}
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

    public static PushPayload test() {
        return new PushPayload("TEST", "탈때야 테스트 알림", "푸시 알림이 정상 동작합니다.", null, "/");
    }
}
