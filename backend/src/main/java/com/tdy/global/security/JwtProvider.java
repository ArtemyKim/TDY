package com.tdy.global.security;

import java.nio.charset.StandardCharsets;
import java.util.Date;

import javax.crypto.SecretKey;

import org.springframework.stereotype.Component;

import com.tdy.global.config.TdyProperties;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;

/**
 * JWT 발급/검증 (FR-08). jjwt 0.12.x 사용, HS256.
 * 토큰 subject = userId, claims: loginId, role. 만료는 tdy.jwt.expiry-days.
 */
@Component
public class JwtProvider {

    private final SecretKey key;
    private final long expiryMillis;

    public JwtProvider(TdyProperties props) {
        String secret = props.getJwt().getSecret();
        if (secret == null || secret.getBytes(StandardCharsets.UTF_8).length < 32) {
            throw new IllegalStateException("tdy.jwt.secret 은 32바이트 이상이어야 합니다.");
        }
        this.key = Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8));
        this.expiryMillis = props.getJwt().getExpiryDays() * 24L * 60 * 60 * 1000;
    }

    public String createToken(long userId, String loginId, String role) {
        Date now = new Date();
        return Jwts.builder()
                .subject(String.valueOf(userId))
                .claim("loginId", loginId)
                .claim("role", role)
                .issuedAt(now)
                .expiration(new Date(now.getTime() + expiryMillis))
                .signWith(key)
                .compact();
    }

    /** 토큰을 검증하고 claims 를 돌려준다. 유효하지 않으면 null. */
    public Claims parse(String token) {
        try {
            return Jwts.parser().verifyWith(key).build().parseSignedClaims(token).getPayload();
        } catch (Exception e) {
            return null;
        }
    }

    /** claims → 인증 주체. 유효하지 않으면 null */
    public UserPrincipal toPrincipal(String token) {
        Claims c = parse(token);
        if (c == null) return null;
        try {
            long id = Long.parseLong(c.getSubject());
            return new UserPrincipal(id, c.get("loginId", String.class), c.get("role", String.class));
        } catch (Exception e) {
            return null;
        }
    }
}
