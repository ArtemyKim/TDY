package com.tdy.domain.user.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** 사용자 설정 화면 요청 DTO (API.md §1 PATCH /users/me/*). */
public final class UserDtos {
    private UserDtos() {}

    /** PATCH /users/me/nickname — 2~10자 */
    public record NicknameRequest(@NotBlank @Size(min = 2, max = 10) String nickname) {}

    /** PATCH /users/me/password — 새 비밀번호 규칙은 서비스에서 검사 (8자+영문+숫자+특수문자) */
    public record PasswordChangeRequest(@NotBlank String currentPassword, @NotBlank String newPassword) {}
}
