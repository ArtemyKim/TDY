package com.tdy.push;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import java.util.Map;

import org.junit.jupiter.api.Test;

import com.tdy.infra.push.FcmSender;
import com.tdy.infra.push.PushPayload;

/** FcmSender.message — PushPayload 를 FCM v1 요청 본문으로 바꾸는 순수 계산 (API.md §10). */
class FcmSenderTest {

    @SuppressWarnings("unchecked")
    private static Map<String, Object> msg(PushPayload p) {
        return (Map<String, Object>) FcmSender.message("tok", p).get("message");
    }

    @SuppressWarnings("unchecked")
    private static String tag(Map<String, Object> m) {
        return ((Map<String, Map<String, String>>) m.get("android")).get("notification").get("tag");
    }

    @Test
    void 루틴_알림은_제목_본문과_이동할_주소를_담고_루틴마다_하나로_합친다() {
        Map<String, Object> m = msg(PushPayload.depart(3, "출발 알림 · 퇴근", "10분 내 출발하세요"));
        assertEquals("tok", m.get("token"));
        assertEquals(Map.of("title", "출발 알림 · 퇴근", "body", "10분 내 출발하세요"), m.get("notification"));
        // data 는 전부 문자열 (FCM 규칙) — routineId 도 "3"
        assertEquals(Map.of("type", "DEPART", "url", "/notification/3", "routineId", "3"), m.get("data"));
        assertEquals("tdy-DEPART-3", tag(m));
    }

    @Test
    void 일정_알림은_routineId_없이_가는_주소로_구분한다() {
        Map<String, Object> m = msg(PushPayload.schedule("SCHEDULE_PRE", "일정 미리 알림", "30분 뒤 출발", "/schedules/7/map"));
        @SuppressWarnings("unchecked")
        Map<String, String> data = (Map<String, String>) m.get("data");
        assertFalse(data.containsKey("routineId"));
        assertEquals("/schedules/7/map", data.get("url"));
        assertEquals("tdy-SCHEDULE_PRE-/schedules/7/map", tag(m));
    }

    @Test
    void 메신저_알림은_종류만으로_합치고_알림_채널은_앱과_같은_id() {
        Map<String, Object> m = msg(PushPayload.chatWeekly("이번 주 요약", "도움이 됐어요 12개"));
        assertEquals("tdy-CHAT_WEEKLY-", tag(m));
        @SuppressWarnings("unchecked")
        Map<String, Object> android = (Map<String, Object>) m.get("android");
        assertEquals("HIGH", android.get("priority"));
        assertEquals("tdy", ((Map<?, ?>) android.get("notification")).get("channel_id"));
    }
}
