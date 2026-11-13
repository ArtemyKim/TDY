package com.tdy.domain.notification.service;

import org.springframework.stereotype.Service;

import com.tdy.domain.notification.dto.PushDtos.SubscribeRequest;
import com.tdy.domain.notification.dto.PushSubscription;
import com.tdy.domain.notification.mapper.PushSubscriptionMapper;
import com.tdy.infra.push.PushPayload;
import com.tdy.infra.push.WebPushSender;

/** 푸시 구독 관리 + 발송 창구 (API.md §8). 루틴 엔진은 이 서비스를 통해 알림을 보낸다. */
@Service
public class PushService {

    private final PushSubscriptionMapper mapper;
    private final WebPushSender sender;

    public PushService(PushSubscriptionMapper mapper, WebPushSender sender) {
        this.mapper = mapper;
        this.sender = sender;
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

    public void sendTest(long userId) {
        sender.sendToUser(userId, PushPayload.test());
    }

    public void send(long userId, PushPayload payload) {
        sender.sendToUser(userId, payload);
    }
}
