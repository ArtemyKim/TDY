package com.tdy.infra.external.kakao;

import java.nio.charset.StandardCharsets;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.util.UriUtils;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.tdy.global.config.TdyProperties;
import com.tdy.global.exception.BusinessException;
import com.tdy.global.exception.ErrorCode;

/**
 * 카카오 로그인 토큰 발급 (POST https://kauth.kakao.com/oauth/token, grant_type=authorization_code) — 톡캘린더 연동용.
 * 브라우저가 카카오 로그인에서 받아 온 인가 코드를 액세스 토큰으로 바꾼다. 클라이언트 시크릿이 필요해서 서버가 대신 한다.
 * 토큰은 서버에 저장하지 않고 그대로 브라우저에 돌려준다(브라우저가 kapi.kakao.com 톡캘린더 API 를 직접 부른다).
 */
@Component
public class KakaoLoginClient {

    private static final Logger log = LoggerFactory.getLogger(KakaoLoginClient.class);
    static final String TOKEN_URL = "https://kauth.kakao.com/oauth/token";

    private final RestClient rest;
    private final ObjectMapper om;
    private final TdyProperties props;

    public KakaoLoginClient(RestClient externalRestClient, ObjectMapper om, TdyProperties props) {
        this.rest = externalRestClient;
        this.om = om;
        this.props = props;
    }

    /** 발급 결과: 액세스 토큰과 남은 유효 시간(초) */
    public record Token(String accessToken, int expiresIn) { }

    public Token exchange(String code, String redirectUri) {
        TdyProperties.Api api = props.getApi();
        if (!api.hasKakaoLoginRestKey()) {
            throw new BusinessException(ErrorCode.KAKAO_LOGIN_FAILED, "서버에 카카오 로그인 키(tdy.api.kakao-login-rest-key)가 없습니다.");
        }
        StringBuilder form = new StringBuilder("grant_type=authorization_code")
                .append("&client_id=").append(enc(api.getKakaoLoginRestKey()))
                .append("&redirect_uri=").append(enc(redirectUri))
                .append("&code=").append(enc(code));
        String secret = api.getKakaoLoginClientSecret();
        if (secret != null && !secret.isBlank()) form.append("&client_secret=").append(enc(secret));
        try {
            String res = rest.post().uri(TOKEN_URL)
                    .contentType(MediaType.parseMediaType("application/x-www-form-urlencoded;charset=utf-8"))
                    .body(form.toString())
                    .retrieve().body(String.class);
            JsonNode j = om.readTree(res == null ? "{}" : res);
            String token = j.path("access_token").asText("");
            if (token.isEmpty()) throw new BusinessException(ErrorCode.KAKAO_LOGIN_FAILED);
            return new Token(token, j.path("expires_in").asInt(21599));
        } catch (BusinessException e) {
            throw e;
        } catch (RestClientResponseException e) {
            // 카카오 오류 본문 { error, error_description, error_code } — 원인(KOE320 인가 코드 만료, KOE010 시크릿 불일치 등)을 그대로 알려 준다
            String desc = "";
            try {
                JsonNode j = om.readTree(e.getResponseBodyAsString(StandardCharsets.UTF_8));
                desc = (j.path("error_code").asText("") + " " + j.path("error_description").asText("")).trim();
            } catch (Exception ignore) { /* 본문이 JSON 이 아니면 상태 코드만 */ }
            log.warn("카카오 토큰 발급 실패: HTTP {} {}", e.getStatusCode().value(), desc);
            throw new BusinessException(ErrorCode.KAKAO_LOGIN_FAILED, "카카오 로그인에 실패했습니다." + (desc.isEmpty() ? "" : " (" + desc + ")"));
        } catch (Exception e) {
            log.warn("카카오 토큰 발급 실패: {}", e.toString());
            throw new BusinessException(ErrorCode.KAKAO_LOGIN_FAILED);
        }
    }

    private static String enc(String s) {
        return UriUtils.encode(s == null ? "" : s, StandardCharsets.UTF_8);
    }
}
