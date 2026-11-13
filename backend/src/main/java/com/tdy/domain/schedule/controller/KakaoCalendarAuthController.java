package com.tdy.domain.schedule.controller;

import java.util.Map;

import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import com.tdy.global.exception.BusinessException;
import com.tdy.global.exception.ErrorCode;
import com.tdy.infra.external.kakao.KakaoLoginClient;

/**
 * 톡캘린더 연동용 카카오 토큰 발급 API 🔒 (API.md §9-2)
 * POST /api/kakao/token { code, redirectUri } → { accessToken, expiresIn }
 * 실패는 400 KAKAO_LOGIN_FAILED — 401 을 쓰면 프론트가 탈때야 로그아웃으로 처리해 버린다.
 */
@RestController
public class KakaoCalendarAuthController {

    private final KakaoLoginClient kakaoLoginClient;

    public KakaoCalendarAuthController(KakaoLoginClient kakaoLoginClient) {
        this.kakaoLoginClient = kakaoLoginClient;
    }

    public record TokenRequest(String code, String redirectUri) { }

    @PostMapping("/api/kakao/token")
    public Map<String, Object> token(@RequestBody TokenRequest req) {
        if (req == null || isBlank(req.code()) || isBlank(req.redirectUri())) {
            throw new BusinessException(ErrorCode.VALIDATION_ERROR, "code, redirectUri 가 필요합니다.");
        }
        KakaoLoginClient.Token t = kakaoLoginClient.exchange(req.code(), req.redirectUri());
        return Map.of("accessToken", t.accessToken(), "expiresIn", t.expiresIn());
    }

    private static boolean isBlank(String s) {
        return s == null || s.isBlank();
    }
}
