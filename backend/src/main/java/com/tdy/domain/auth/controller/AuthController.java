package com.tdy.domain.auth.controller;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.tdy.domain.auth.dto.AuthDtos.CheckIdResponse;
import com.tdy.domain.auth.dto.AuthDtos.LoginRequest;
import com.tdy.domain.auth.dto.AuthDtos.LoginResponse;
import com.tdy.domain.auth.dto.AuthDtos.PasswordResetConfirm;
import com.tdy.domain.auth.dto.AuthDtos.PasswordResetRequest;
import com.tdy.domain.auth.dto.AuthDtos.SignupRequest;
import com.tdy.domain.auth.service.AuthService;
import com.tdy.domain.user.dto.UserResponse;
import com.tdy.domain.user.service.UserService;
import com.tdy.global.security.UserPrincipal;

import jakarta.validation.Valid;

/**
 * 인증 API (API.md §1, FR-08)
 * GET /api/auth/check-id?loginId=, POST /signup, /login, /password-reset/request, /password-reset/confirm, GET /api/auth/me 🔒
 */
@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private final AuthService authService;
    private final UserService userService;

    public AuthController(AuthService authService, UserService userService) {
        this.authService = authService;
        this.userService = userService;
    }

    @GetMapping("/check-id")
    public CheckIdResponse checkId(@RequestParam String loginId) {
        return new CheckIdResponse(authService.isLoginIdAvailable(loginId));
    }

    @PostMapping("/signup")
    public ResponseEntity<LoginResponse> signup(@Valid @RequestBody SignupRequest req) {
        return ResponseEntity.status(HttpStatus.CREATED).body(authService.signup(req));
    }

    @PostMapping("/login")
    public LoginResponse login(@Valid @RequestBody LoginRequest req) {
        return authService.login(req);
    }

    @GetMapping("/me")
    public UserResponse me(@AuthenticationPrincipal UserPrincipal me) {
        return userService.me(me.id());
    }

    @PostMapping("/password-reset/request")
    public ResponseEntity<Void> resetRequest(@Valid @RequestBody PasswordResetRequest req) {
        authService.requestPasswordReset(req.loginId(), req.email());
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/password-reset/confirm")
    public ResponseEntity<Void> resetConfirm(@Valid @RequestBody PasswordResetConfirm req) {
        authService.confirmPasswordReset(req.token(), req.newPassword());
        return ResponseEntity.noContent().build();
    }
}
