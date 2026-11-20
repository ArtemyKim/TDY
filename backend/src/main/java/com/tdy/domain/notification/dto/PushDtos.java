package com.tdy.domain.notification.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

/** 푸시 API 요청/응답 DTO (API.md §8). */
public final class PushDtos {
    private PushDtos() {}

    /** 브라우저 PushSubscription.toJSON() 형태 */
    public record SubscribeRequest(@NotBlank String endpoint, @NotNull Keys keys, Long expirationTime) {}

    public record Keys(@NotBlank String p256dh, @NotBlank String auth) {}

    public record UnsubscribeRequest(@NotBlank String endpoint) {}

    public record VapidPublicKeyResponse(String publicKey) {}

    /** 안드로이드 앱이 FCM 에서 받은 기기 토큰 */
    public record FcmTokenRequest(@NotBlank String token) {}
}
