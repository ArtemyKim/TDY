package com.tdy.global.security;

import java.util.List;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

import com.tdy.global.config.TdyProperties;

/**
 * Spring Security 설정 (FR-08, NFR-03).
 * - 세션 없는 JWT 인증, BCrypt 비밀번호 해시
 * - 공개: /api/health, /api/config/public, POST /api/auth/*, GET /api/auth/check-id, GET /api/push/vapid-public-key,
 *         POST /api/transit/routes, /ws/**, 그리고 🔒 가 아닌 GET 전부 (검색/노선/정류장/역/예측/이례상황/채팅 읽기/SSE)
 * - 보호(ROLE_USER): 루틴/스케줄러 일정/즐겨찾기/최근검색/푸시구독/users/me(닉네임·비밀번호·설정·탈퇴)/auth/me 와 그 외 모든 쓰기 요청
 * - 인증 실패 시 리다이렉트 대신 401 JSON { code: "UNAUTHORIZED" }
 */
@Configuration
@EnableWebSecurity
public class SecurityConfig {

    private final JwtAuthFilter jwtAuthFilter;
    private final TdyProperties props;

    public SecurityConfig(JwtAuthFilter jwtAuthFilter, TdyProperties props) {
        this.jwtAuthFilter = jwtAuthFilter;
        this.props = props;
    }

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    @Bean
    public SecurityFilterChain filterChain(HttpSecurity http) throws Exception {
        http
            .csrf(csrf -> csrf.disable())
            .cors(cors -> cors.configurationSource(corsConfigurationSource()))
            .sessionManagement(sm -> sm.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
            .formLogin(f -> f.disable())
            .httpBasic(b -> b.disable())
            .exceptionHandling(eh -> eh
                .authenticationEntryPoint((req, res, e) -> writeJson(res, 401, "UNAUTHORIZED", "로그인이 필요합니다."))
                .accessDeniedHandler((req, res, e) -> writeJson(res, 403, "FORBIDDEN", "권한이 없습니다.")))
            .authorizeHttpRequests(auth -> auth
                .requestMatchers(HttpMethod.OPTIONS, "/**").permitAll()
                .requestMatchers("/api/health", "/api/config/public", "/actuator/health", "/ws/**", "/error").permitAll()
                .requestMatchers(HttpMethod.POST, "/api/auth/signup", "/api/auth/login",
                        "/api/auth/password-reset/request", "/api/auth/password-reset/confirm").permitAll()
                .requestMatchers(HttpMethod.GET, "/api/push/vapid-public-key", "/api/auth/check-id").permitAll()
                // 🔒 GET
                .requestMatchers(HttpMethod.GET, "/api/auth/me", "/api/routines/**", "/api/schedules/**",
                        "/api/favorites/**", "/api/recent-searches/**", "/api/chat/me").authenticated()
                // 공개 GET: 검색/노선/정류장/실시간/예측/지하철/채팅 읽기/이례상황/SSE
                .requestMatchers(HttpMethod.GET, "/api/**").permitAll()
                // 대중교통 경로탐색은 비회원도 사용 가능 (FR-02)
                .requestMatchers(HttpMethod.POST, "/api/transit/routes").permitAll()
                // 그 외 쓰기 요청은 로그인 필요
                .requestMatchers("/api/**").authenticated()
                .anyRequest().permitAll())
            .addFilterBefore(jwtAuthFilter, UsernamePasswordAuthenticationFilter.class);
        return http.build();
    }

    /** Security 레벨 CORS (WebMvc 의 CORS 와 동일한 설정, preflight 가 필터에서 먼저 처리되도록) */
    @Bean
    public CorsConfigurationSource corsConfigurationSource() {
        CorsConfiguration cfg = new CorsConfiguration();
        cfg.setAllowedOrigins(List.of(props.getCors().originsArray()));
        cfg.setAllowedMethods(List.of("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS"));
        cfg.setAllowedHeaders(List.of("*"));
        cfg.setAllowCredentials(true);
        cfg.setMaxAge(3600L);
        UrlBasedCorsConfigurationSource src = new UrlBasedCorsConfigurationSource();
        src.registerCorsConfiguration("/**", cfg);
        return src;
    }

    private static void writeJson(jakarta.servlet.http.HttpServletResponse res, int status, String code, String msg)
            throws java.io.IOException {
        res.setStatus(status);
        res.setContentType(MediaType.APPLICATION_JSON_VALUE);
        res.setCharacterEncoding("UTF-8");
        res.getWriter().write("{\"code\":\"" + code + "\",\"message\":\"" + msg + "\"}");
    }
}
