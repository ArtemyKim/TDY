package com.tdy.domain.notification.controller;

import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.tdy.domain.notification.dto.PushDtos.FcmTokenRequest;
import com.tdy.domain.notification.dto.PushDtos.SubscribeRequest;
import com.tdy.domain.notification.dto.PushDtos.UnsubscribeRequest;
import com.tdy.domain.notification.dto.PushDtos.VapidPublicKeyResponse;
import com.tdy.domain.notification.service.PushService;
import com.tdy.global.security.UserPrincipal;

import jakarta.validation.Valid;

/**
 * 푸시 알림 API (API.md §8, PWA)
 * GET /api/push/vapid-public-key (공개), POST/DELETE /api/push/subscriptions 🔒, POST/DELETE /api/push/fcm-tokens 🔒(안드로이드 앱), POST /api/push/test 🔒
 */
@RestController
@RequestMapping("/api/push")
public class PushController {

    private final PushService pushService;

    public PushController(PushService pushService) {
        this.pushService = pushService;
    }

    @GetMapping("/vapid-public-key")
    public VapidPublicKeyResponse publicKey() {
        return new VapidPublicKeyResponse(pushService.vapidPublicKey());
    }

    @PostMapping("/subscriptions")
    public ResponseEntity<Void> subscribe(@AuthenticationPrincipal UserPrincipal me, @Valid @RequestBody SubscribeRequest req) {
        pushService.subscribe(me.id(), req);
        return ResponseEntity.noContent().build();
    }

    @DeleteMapping("/subscriptions")
    public ResponseEntity<Void> unsubscribe(@AuthenticationPrincipal UserPrincipal me, @Valid @RequestBody UnsubscribeRequest req) {
        pushService.unsubscribe(me.id(), req.endpoint());
        return ResponseEntity.noContent().build();
    }

    /** 안드로이드 앱: FCM 기기 토큰 등록 (같은 토큰을 다시 보내도 된다) */
    @PostMapping("/fcm-tokens")
    public ResponseEntity<Void> registerFcmToken(@AuthenticationPrincipal UserPrincipal me, @Valid @RequestBody FcmTokenRequest req) {
        pushService.registerFcmToken(me.id(), req.token());
        return ResponseEntity.noContent().build();
    }

    @DeleteMapping("/fcm-tokens")
    public ResponseEntity<Void> removeFcmToken(@AuthenticationPrincipal UserPrincipal me, @Valid @RequestBody FcmTokenRequest req) {
        pushService.removeFcmToken(me.id(), req.token());
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/test")
    public ResponseEntity<Void> test(@AuthenticationPrincipal UserPrincipal me) {
        pushService.sendTest(me.id());
        return ResponseEntity.noContent().build();
    }
}
