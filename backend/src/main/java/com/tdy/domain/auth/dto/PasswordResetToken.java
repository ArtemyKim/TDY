package com.tdy.domain.auth.dto;

import java.time.OffsetDateTime;

/**
 * password_reset_tokens 한 행 (FR-08 비밀번호 찾기).
 */
public class PasswordResetToken {
    private Long id;
    private Long userId;
    private String token;
    private OffsetDateTime expiresAt;
    private Boolean used;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public Long getUserId() { return userId; }
    public void setUserId(Long userId) { this.userId = userId; }
    public String getToken() { return token; }
    public void setToken(String token) { this.token = token; }
    public OffsetDateTime getExpiresAt() { return expiresAt; }
    public void setExpiresAt(OffsetDateTime expiresAt) { this.expiresAt = expiresAt; }
    public Boolean getUsed() { return used; }
    public void setUsed(Boolean used) { this.used = used; }
}
