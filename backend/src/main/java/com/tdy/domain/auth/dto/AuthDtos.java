package com.tdy.domain.auth.dto;

import com.tdy.domain.user.dto.UserResponse;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * 인증 API 요청/응답 DTO 모음 (API.md §1, FR-08).
 * 아이디 영문·숫자 4~16자, 닉네임 2~10자, 비밀번호 규칙(8자+영문+숫자+특수문자)은 UserService 에서 한 번 더 검사한다.
 */
public final class AuthDtos {

    private AuthDtos() {}

    public record SignupRequest(
            @NotBlank @Pattern(regexp = "[A-Za-z0-9]{4,16}") String loginId,
            @NotBlank @Size(min = 8, max = 100) String password,
            @NotBlank @Size(max = 120) @Pattern(regexp = "[^@\\s]+@[^@\\s]+\\.[^@\\s]+") String email,
            @NotBlank @Size(min = 2, max = 10) String nickname,
            @NotNull Boolean agreeLocation) {}

    /** GET /auth/check-id 응답 */
    public record CheckIdResponse(boolean available) {}

    public record LoginRequest(@NotBlank String loginId, @NotBlank String password) {}

    /** 로그인·회원가입 공통 응답 { accessToken, user } */
    public record LoginResponse(String accessToken, UserResponse user) {}

    public record PasswordResetRequest(@NotBlank String loginId, @NotBlank String email) {}

    public record PasswordResetConfirm(@NotBlank String token, @NotBlank String newPassword) {}
}
