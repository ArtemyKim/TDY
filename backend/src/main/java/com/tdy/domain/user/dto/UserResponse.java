package com.tdy.domain.user.dto;

/**
 * API 응답용 User (API.md §1). 비밀번호 해시는 포함하지 않는다.
 * { id, loginId, nickname, email, role, settings:{ push, departAlarm, boardingCheck, alightAlarm } }
 */
public record UserResponse(Long id, String loginId, String nickname, String email, String role, NotificationSettings settings) {
}
