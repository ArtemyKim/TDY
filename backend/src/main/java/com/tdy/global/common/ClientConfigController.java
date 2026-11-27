package com.tdy.global.common;

import java.util.LinkedHashMap;
import java.util.Map;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import com.tdy.global.config.TdyProperties;

/**
 * 프론트엔드 공개 설정 API (API.md §0): GET /api/config/public → { mapProvider, tmapAppKey, kakaoJsKey, chatRadiusM, chatTtlHours }
 *
 * 모든 키를 backend/application-local.yml 한 파일에서 관리하기 위해,
 * 프론트엔드가 브라우저에서 꼭 써야 하는 값(지도 JS SDK 키와 어느 지도를 쓸지)을 여기서 내려준다.
 *
 * ⚠ 여기에는 "브라우저에 노출돼도 되는 값"만 넣는다.
 *   지도 JS 키(TMAP 앱키·카카오 JavaScript 키)는 어차피 지도 스크립트 주소에 그대로 실리므로 공개값이며,
 *   각 콘솔의 허용 도메인 설정으로 보호한다. 카카오 REST 키는 서버 전용이라 넣지 않는다.
 *   공공데이터 키·DB 비밀번호·JWT 키·VAPID 개인키는 절대 넣지 않는다 (NFR-03).
 */
@RestController
public class ClientConfigController {

    private final TdyProperties props;

    public ClientConfigController(TdyProperties props) {
        this.props = props;
    }

    @GetMapping("/api/config/public")
    public Map<String, Object> publicConfig() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("mapProvider", props.getApi().effectiveMapProvider()); // tmap | kakao — 프론트가 이 지도 SDK 를 띄운다
        m.put("tmapAppKey", props.getApi().getTmapKey());
        m.put("kakaoJsKey", props.getApi().getKakaoJsKey());
        m.put("chatRadiusM", props.getChat().getRadiusM());
        m.put("chatTtlHours", props.getChat().getTtlHours());
        // 카카오 로그인 인가 요청(kauth.kakao.com/oauth/authorize)의 client_id — 주소에 그대로 실리는 공개값. 시크릿은 서버에만 둔다
        m.put("kakaoLoginClientId", props.getApi().getKakaoLoginRestKey());
        // 구글 로그인 인가 요청(accounts.google.com/o/oauth2/v2/auth)의 client_id — 마찬가지로 주소에 실리는 공개값
        m.put("googleClientId", props.getApi().getGoogleClientId());
        return m;
    }
}
