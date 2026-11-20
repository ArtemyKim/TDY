package com.tdy.domain.notification.service;

import org.springframework.stereotype.Service;

import com.tdy.domain.notification.dto.PushDtos.SubscribeRequest;
import com.tdy.domain.notification.dto.PushSubscription;
import com.tdy.domain.notification.mapper.FcmTokenMapper;
import com.tdy.domain.notification.mapper.PushSubscriptionMapper;
import com.tdy.infra.push.FcmSender;
import com.tdy.infra.push.PushCard;
import com.tdy.infra.push.PushPayload;
import com.tdy.infra.push.WebPushSender;

/**
 * 푸시 구독 관리 + 발송 창구 (API.md §10). 루틴 엔진은 이 서비스를 통해 알림을 보낸다.
 * 받는 쪽이 둘이다 — 브라우저(웹 푸시 구독)와 안드로이드 앱(FCM 토큰). 발송은 양쪽 모두에 한다 (루틴 알림은 앱에 잠금화면 카드로 간다).
 */
@Service
public class PushService {

    private final PushSubscriptionMapper mapper;
    private final FcmTokenMapper fcmTokenMapper;
    private final WebPushSender sender;
    private final FcmSender fcmSender;

    public PushService(PushSubscriptionMapper mapper, FcmTokenMapper fcmTokenMapper, WebPushSender sender, FcmSender fcmSender) {
        this.mapper = mapper;
        this.fcmTokenMapper = fcmTokenMapper;
        this.sender = sender;
        this.fcmSender = fcmSender;
    }

    public String vapidPublicKey() {
        return sender.publicKey();
    }

    public void subscribe(long userId, SubscribeRequest req) {
        PushSubscription s = new PushSubscription();
        s.setUserId(userId);
        s.setEndpoint(req.endpoint());
        s.setP256dh(req.keys().p256dh());
        s.setAuth(req.keys().auth());
        mapper.upsert(s);
    }

    public void unsubscribe(long userId, String endpoint) {
        mapper.deleteByUserAndEndpoint(userId, endpoint);
    }

    /** 안드로이드 앱의 FCM 토큰 등록 (앱에서 알림을 켤 때) */
    public void registerFcmToken(long userId, String token) {
        fcmTokenMapper.upsert(userId, token);
    }

    public void removeFcmToken(long userId, String token) {
        fcmTokenMapper.deleteByUserAndToken(userId, token);
    }

    public void sendTest(long userId) {
        send(userId, PushPayload.test());
    }

    public void send(long userId, PushPayload payload) {
        sender.sendToUser(userId, payload);
        fcmSender.sendToUser(userId, payload);
    }

    /**
     * 루틴 알림(출발·탑승 확인): 브라우저에는 payload 를, 안드로이드 앱에는 같은 순간의 잠금화면 카드를 소리와 함께 보낸다
     * — 앱에 일반 알림과 카드가 따로 두 개 뜨지 않게. 카드를 만들 수 없으면(card == null) 앱에도 payload 를 보낸다.
     */
    public void send(long userId, PushPayload payload, PushCard card) {
        sender.sendToUser(userId, payload);
        if (card != null) fcmSender.sendCard(userId, card.withAlert(true));
        else fcmSender.sendToUser(userId, payload);
    }

    /** 안드로이드 앱의 잠금화면 루틴 카드 내용만 조용히 바꾼다 (브라우저에는 보내지 않는다) */
    public void sendCard(long userId, PushCard card) {
        fcmSender.sendCard(userId, card);
    }
}
