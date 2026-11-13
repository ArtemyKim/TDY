package com.tdy.global.security;

import java.security.Principal;
import java.util.List;

import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.SimpleGrantedAuthority;

/**
 * JWT 에서 복원한 로그인 사용자 정보. 컨트롤러에서 @AuthenticationPrincipal 로 받는다.
 * Principal 을 구현해 STOMP 의 사용자 큐(/user/queue/...) 이름으로도 loginId 가 쓰이게 한다.
 */
public record UserPrincipal(long id, String loginId, String role) implements Principal {

    @Override
    public String getName() {
        return loginId;
    }

    /** Spring Security 가 이해하는 Authentication 객체로 변환 */
    public Authentication toAuthentication() {
        return new UsernamePasswordAuthenticationToken(this, null,
                List.of(new SimpleGrantedAuthority(role == null ? "ROLE_USER" : role)));
    }
}
