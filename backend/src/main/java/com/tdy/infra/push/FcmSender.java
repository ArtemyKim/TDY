package com.tdy.infra.push;

import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.google.auth.oauth2.GoogleCredentials;
import com.google.auth.oauth2.ServiceAccountCredentials;
import com.tdy.domain.notification.mapper.FcmTokenMapper;
import com.tdy.global.config.TdyProperties;

/**
 * FCM(Firebase Cloud Messaging) 발송기 — 안드로이드 앱(Capacitor)으로 가는 푸시 (FR-07, API.md §10).
 * 앱 안의 WebView 는 웹 푸시를 못 받으므로, 브라우저용 WebPushSender 와 나란히 같은 PushPayload 를 FCM 으로도 보낸다.
 * 서비스 계정 키(JSON) 경로(tdy.push.fcm-service-account)가 없으면 보내지 않는다 (OFF) — 키 없이도 서버가 뜨도록.
 * FCM HTTP v1 API 를 직접 부른다 (Firebase Admin SDK 대신 구글 인증 라이브러리만 써서 의존성을 줄였다).
 */
@Component
public class FcmSender {

    private static final Logger log = LoggerFactory.getLogger(FcmSender.class);
    private static final String SCOPE = "https://www.googleapis.com/auth/firebase.messaging";
    /** 앱이 만드는 알림 채널 id — frontend/src/composables/usePush.js 의 createChannel 과 같아야 한다 */
    public static final String CHANNEL_ID = "tdy";

    private final ObjectMapper om;
    private final FcmTokenMapper tokenMapper;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
    private GoogleCredentials credentials; // null 이면 OFF
    private String sendUrl;

    public FcmSender(TdyProperties props, ObjectMapper om, FcmTokenMapper tokenMapper) {
        this.om = om;
        this.tokenMapper = tokenMapper;
        String path = props.getPush().getFcmServiceAccount();
        if (path == null || path.isBlank()) {
            log.info("[FCM] 서비스 계정 키 경로 없음 — 앱 푸시 OFF (tdy.push.fcm-service-account)");
            return;
        }
        try (InputStream in = Files.newInputStream(Path.of(path.trim()))) {
            ServiceAccountCredentials sa = ServiceAccountCredentials.fromStream(in);
            this.credentials = sa.createScoped(SCOPE);
            this.sendUrl = "https://fcm.googleapis.com/v1/projects/" + sa.getProjectId() + "/messages:send";
            log.info("[FCM] 서비스 계정 키 로드 완료 — 앱 푸시 사용 (project={})", sa.getProjectId());
        } catch (Exception e) {
            log.error("[FCM] 서비스 계정 키를 읽지 못해 앱 푸시 OFF: {}", e.toString());
            this.credentials = null;
        }
    }

    public boolean enabled() {
        return credentials != null;
    }

    /** 사용자의 모든 앱 토큰에 알림 발송 (제목·본문이 있는 일반 알림) */
    public void sendToUser(long userId, PushPayload payload) {
        post(userId, token -> message(token, payload));
    }

    /** 사용자의 모든 앱 토큰에 잠금화면 루틴 카드 발송 — 앱이 직접 그리는 데이터 전용 메시지 */
    public void sendCard(long userId, PushCard card) {
        post(userId, token -> cardMessage(token, card));
    }

    /** 사용자의 모든 앱 토큰에 발송. FCM 이 등록되지 않은 토큰(404)이라고 하면 지운다. */
    private void post(long userId, Function<String, Map<String, Object>> body) {
        if (credentials == null) return;
        List<String> tokens = tokenMapper.findTokensByUser(userId);
        if (tokens.isEmpty()) return;
        String accessToken;
        try {
            credentials.refreshIfExpired();
            accessToken = credentials.getAccessToken().getTokenValue();
        } catch (Exception e) {
            log.warn("[FCM] 접근 토큰 발급 실패: {}", e.toString());
            return;
        }
        for (String token : tokens) {
            try {
                String json = om.writeValueAsString(body.apply(token));
                HttpRequest req = HttpRequest.newBuilder(URI.create(sendUrl))
                        .timeout(Duration.ofSeconds(8))
                        .header("Authorization", "Bearer " + accessToken)
                        .header("Content-Type", "application/json; charset=UTF-8")
                        .POST(HttpRequest.BodyPublishers.ofString(json, StandardCharsets.UTF_8))
                        .build();
                HttpResponse<String> res = http.send(req, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
                if (res.statusCode() == 404) {
                    log.info("[FCM] 등록이 풀린 토큰 삭제 token={}", abbreviate(token));
                    tokenMapper.deleteByToken(token);
                } else if (res.statusCode() >= 300) {
                    log.warn("[FCM] 발송 실패 status={} token={} body={}", res.statusCode(), abbreviate(token), abbreviate(res.body(), 300));
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return;
            } catch (Exception e) {
                log.warn("[FCM] 발송 오류 token={}: {}", abbreviate(token), e.toString());
            }
        }
    }

    /**
     * 순수 계산: PushPayload → FCM v1 요청 본문.
     *   notification : 앱이 꺼져 있어도 시스템이 알림창에 띄운다 (제목·본문)
     *   data         : 알림을 눌렀을 때 앱이 읽는 값 — 전부 문자열이어야 한다 (url = 이동할 화면)
     *   android.tag  : 같은 tag 는 하나로 합친다 — 웹(sw.js)과 같은 규칙: 루틴은 루틴마다, 일정은 가는 주소마다
     */
    public static Map<String, Object> message(String token, PushPayload p) {
        Map<String, String> data = new LinkedHashMap<>();
        if (p.type() != null) data.put("type", p.type());
        if (p.url() != null) data.put("url", p.url());
        if (p.routineId() != null) data.put("routineId", String.valueOf(p.routineId()));

        String key = p.routineId() != null ? String.valueOf(p.routineId())
                : p.type() != null && p.type().startsWith("SCHEDULE_") && p.url() != null ? p.url() : "";
        String tag = p.type() == null ? "tdy" : "tdy-" + p.type() + "-" + key;

        Map<String, Object> message = new LinkedHashMap<>();
        message.put("token", token);
        message.put("notification", Map.of("title", p.title() == null ? "탈때야" : p.title(), "body", p.body() == null ? "" : p.body()));
        message.put("data", data);
        message.put("android", Map.of("priority", "HIGH", "notification", Map.of("channel_id", CHANNEL_ID, "tag", tag)));
        return Map.of("message", message);
    }

    /**
     * 순수 계산: PushCard → FCM v1 요청 본문. notification 없이 data 만 보낸다 —
     * notification 이 있으면 앱이 꺼져 있을 때 시스템이 기본 모양으로 띄워 버려 카드를 그릴 수 없다.
     *   ttl 120s : 매 분 새 내용을 보내므로, 늦게 도착할 옛 내용은 버린다.
     *   카드 내리기(stage 0)만 1시간 — 한 번만 보내는데, 폰이 잠깐 꺼져 있어 못 받으면 지난 카드가 그대로 남기 때문
     */
    public static Map<String, Object> cardMessage(String token, PushCard card) {
        Map<String, Object> message = new LinkedHashMap<>();
        message.put("token", token);
        message.put("data", card.toData());
        message.put("android", Map.of("priority", "HIGH", "ttl", card.stage() == 0 ? "3600s" : "120s"));
        return Map.of("message", message);
    }

    /** 토큰은 로그에 앞부분만 남긴다 */
    private static String abbreviate(String s) {
        return abbreviate(s, 24);
    }

    private static String abbreviate(String s, int max) {
        return s == null ? null : (s.length() > max ? s.substring(0, max) + "…" : s);
    }
}
