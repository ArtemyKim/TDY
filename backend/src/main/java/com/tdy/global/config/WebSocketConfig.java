package com.tdy.global.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.messaging.simp.config.ChannelRegistration;
import org.springframework.messaging.simp.config.MessageBrokerRegistry;
import org.springframework.web.socket.config.annotation.EnableWebSocketMessageBroker;
import org.springframework.web.socket.config.annotation.StompEndpointRegistry;
import org.springframework.web.socket.config.annotation.WebSocketMessageBrokerConfigurer;

import com.tdy.global.security.StompAuthInterceptor;

/**
 * WebSocket + STOMP 설정 (익명 메신저, API.md §12).
 * - 엔드포인트 /ws (순수 WebSocket + SockJS 폴백), 허용 origin = tdy.cors.allowed-origins
 * - 심플 브로커 /topic(/topic/chat/stop/{stopId}, /topic/chat/all), 앱 prefix /app(/app/chat), 사용자 큐 /user(/user/queue/errors)
 * - CONNECT 시 Authorization 헤더의 JWT 로 인증 (StompAuthInterceptor)
 */
@Configuration
@EnableWebSocketMessageBroker
public class WebSocketConfig implements WebSocketMessageBrokerConfigurer {

    private final TdyProperties props;
    private final StompAuthInterceptor authInterceptor;

    public WebSocketConfig(TdyProperties props, StompAuthInterceptor authInterceptor) {
        this.props = props;
        this.authInterceptor = authInterceptor;
    }

    @Override
    public void registerStompEndpoints(StompEndpointRegistry registry) {
        String[] origins = props.getCors().originsArray();
        registry.addEndpoint("/ws").setAllowedOrigins(origins);
        registry.addEndpoint("/ws").setAllowedOrigins(origins).withSockJS();
    }

    @Override
    public void configureMessageBroker(MessageBrokerRegistry registry) {
        registry.enableSimpleBroker("/topic", "/queue");
        registry.setApplicationDestinationPrefixes("/app");
        registry.setUserDestinationPrefix("/user");
    }

    @Override
    public void configureClientInboundChannel(ChannelRegistration registration) {
        registration.interceptors(authInterceptor);
    }
}
