package com.tdy.global.security;

import java.io.IOException;

import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * 요청마다 Authorization: Bearer <JWT> 헤더를 읽어 SecurityContext 에 사용자를 넣는 필터 (FR-08).
 * 토큰이 없거나 잘못되면 그냥 익명으로 통과시키고, 보호된 경로는 SecurityConfig 가 401 로 막는다.
 */
@Component
public class JwtAuthFilter extends OncePerRequestFilter {

    private final JwtProvider jwtProvider;

    public JwtAuthFilter(JwtProvider jwtProvider) {
        this.jwtProvider = jwtProvider;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String header = request.getHeader("Authorization");
        if (header != null && header.startsWith("Bearer ")) {
            UserPrincipal principal = jwtProvider.toPrincipal(header.substring(7).trim());
            if (principal != null) {
                SecurityContextHolder.getContext().setAuthentication(principal.toAuthentication());
            }
        }
        chain.doFilter(request, response);
    }
}
