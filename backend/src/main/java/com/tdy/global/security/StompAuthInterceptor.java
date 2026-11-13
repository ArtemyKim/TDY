package com.tdy.global.security;

import org.springframework.messaging.Message;
import org.springframework.messaging.MessageChannel;
import org.springframework.messaging.simp.stomp.StompCommand;
import org.springframework.messaging.simp.stomp.StompHeaderAccessor;
import org.springframework.messaging.support.ChannelInterceptor;
import org.springframework.messaging.support.MessageHeaderAccessor;
import org.springframework.stereotype.Component;

/**
 * STOMP 채널 인터셉터. CONNECT 프레임의 Authorization: Bearer <JWT> 로 사용자를 세션에 붙인다.
 * 익명(토큰 없음)은 SUBSCRIBE 는 허용하고 SEND 는 거부한다 (요구사항 §3: 비회원은 읽기 전용).
 */
@Component
public class StompAuthInterceptor implements ChannelInterceptor {

    private final JwtProvider jwtProvider;

    public StompAuthInterceptor(JwtProvider jwtProvider) {
        this.jwtProvider = jwtProvider;
    }

    @Override
    public Message<?> preSend(Message<?> message, MessageChannel channel) {
        StompHeaderAccessor accessor = MessageHeaderAccessor.getAccessor(message, StompHeaderAccessor.class);
        if (accessor == null) return message;
        if (StompCommand.CONNECT.equals(accessor.getCommand())) {
            String header = accessor.getFirstNativeHeader("Authorization");
            if (header != null && header.startsWith("Bearer ")) {
                UserPrincipal p = jwtProvider.toPrincipal(header.substring(7).trim());
                if (p != null) accessor.setUser(p.toAuthentication());
            }
        } else if (StompCommand.SEND.equals(accessor.getCommand())) {
            if (accessor.getUser() == null) {
                throw new org.springframework.messaging.MessagingException("UNAUTHORIZED: 로그인 후 메시지를 보낼 수 있습니다.");
            }
        }
        return message;
    }
}
