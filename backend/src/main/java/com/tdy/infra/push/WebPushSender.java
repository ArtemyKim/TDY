package com.tdy.infra.push;

import java.security.Security;
import java.util.List;

import org.bouncycastle.jce.provider.BouncyCastleProvider;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.tdy.domain.notification.dto.PushSubscription;
import com.tdy.domain.notification.mapper.PushSubscriptionMapper;
import com.tdy.global.config.TdyProperties;

import nl.martijndwars.webpush.Notification;
import nl.martijndwars.webpush.PushService;

/**
 * Web Push(VAPID) 발송기. 루틴 알람(FR-07)·테스트 알림을 사용자의 모든 구독에 보낸다.
 * VAPID 키가 없으면 실제로 보내지 않고 INFO 로그로 payload 를 출력한다 (LOG_ONLY) — 키 없이도 개발이 가능하도록.
 * 키 생성: VS Code F5 목록 "VAPID 푸시 키 만들기" (Eclipse: VapidKeyGenerator.java 우클릭 → Run As → Java Application)
 */
@Component
public class WebPushSender {

    private static final Logger log = LoggerFactory.getLogger(WebPushSender.class);

    private final TdyProperties props;
    private final ObjectMapper om;
    private final PushSubscriptionMapper subscriptionMapper;
    private PushService pushService; // null 이면 LOG_ONLY

    public WebPushSender(TdyProperties props, ObjectMapper om, PushSubscriptionMapper subscriptionMapper) {
        this.props = props;
        this.om = om;
        this.subscriptionMapper = subscriptionMapper;
        if (props.getPush().hasKeys()) {
            try {
                if (Security.getProvider("BC") == null) Security.addProvider(new BouncyCastleProvider());
                this.pushService = new PushService(props.getPush().getVapidPublic(), props.getPush().getVapidPrivate(),
                        props.getPush().getSubject());
                log.info("[푸시] VAPID 키 로드 완료 — 실제 발송 모드");
            } catch (Exception e) {
                log.error("[푸시] VAPID 키 초기화 실패, LOG_ONLY 로 동작: {}", e.toString());
                this.pushService = null;
            }
        } else {
            log.info("[푸시] VAPID 키 없음 — LOG_ONLY 모드 (payload 를 로그로 출력)");
        }
    }

    /** /api/health 의 push 상태 */
    public String mode() {
        return pushService == null ? "LOG_ONLY" : "ENABLED";
    }

    public String publicKey() {
        return props.getPush().getVapidPublic();
    }

    /** 사용자의 모든 구독에 발송. 만료(404/410)된 구독은 삭제한다. */
    public void sendToUser(long userId, PushPayload payload) {
        List<PushSubscription> subs = subscriptionMapper.findByUser(userId);
        String json;
        try {
            json = om.writeValueAsString(payload);
        } catch (Exception e) {
            log.error("[푸시] payload 직렬화 실패", e);
            return;
        }
        if (pushService == null) {
            log.info("[푸시 LOG_ONLY] userId={} 구독 {}건 payload={}", userId, subs.size(), json);
            return;
        }
        if (subs.isEmpty()) {
            // 예전에는 debug 라 로그에 안 보여서, "보냈다고 기록됐는데 아무 데도 안 간" 경우를 알 수 없었다
            log.warn("[푸시] userId={} 는 알림을 켠 브라우저가 없어 푸시를 보내지 못했습니다 ({}) — 그 계정으로 로그인한 브라우저에서 설정 > 알림을 켜야 합니다",
                    userId, payload.type());
            return;
        }
        for (PushSubscription s : subs) {
            try {
                Notification n = new Notification(s.getEndpoint(), s.getP256dh(), s.getAuth(), json.getBytes(java.nio.charset.StandardCharsets.UTF_8));
                var res = pushService.send(n);
                int status = res.getStatusLine().getStatusCode();
                if (status == 404 || status == 410) {
                    log.info("[푸시] 만료된 구독 삭제 endpoint={}", abbreviate(s.getEndpoint()));
                    subscriptionMapper.deleteByEndpoint(s.getEndpoint());
                } else if (status >= 300) {
                    log.warn("[푸시] 발송 실패 status={} endpoint={}", status, abbreviate(s.getEndpoint()));
                }
            } catch (Exception e) {
                log.warn("[푸시] 발송 오류 endpoint={}: {}", abbreviate(s.getEndpoint()), e.toString());
            }
        }
    }

    private static String abbreviate(String s) {
        return s == null ? null : (s.length() > 60 ? s.substring(0, 60) + "…" : s);
    }
}
