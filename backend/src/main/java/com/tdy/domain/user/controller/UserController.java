package com.tdy.domain.user.controller;

import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.tdy.domain.user.dto.NotificationSettings;
import com.tdy.domain.user.dto.UserDtos.NicknameRequest;
import com.tdy.domain.user.dto.UserDtos.PasswordChangeRequest;
import com.tdy.domain.user.dto.UserResponse;
import com.tdy.domain.user.service.UserService;
import com.tdy.global.security.UserPrincipal;

import jakarta.validation.Valid;

/**
 * 사용자 API 🔒 (API.md §1 설정 화면, FR-08, NFR-07)
 * PATCH /api/users/me/nickname, PATCH /api/users/me/password, PATCH /api/users/me/settings, DELETE /api/users/me
 */
@RestController
@RequestMapping("/api/users")
public class UserController {

    private final UserService userService;

    public UserController(UserService userService) {
        this.userService = userService;
    }

    @PatchMapping("/me/nickname")
    public UserResponse nickname(@AuthenticationPrincipal UserPrincipal me, @Valid @RequestBody NicknameRequest req) {
        return userService.changeNickname(me.id(), req.nickname());
    }

    @PatchMapping("/me/password")
    public ResponseEntity<Void> password(@AuthenticationPrincipal UserPrincipal me, @Valid @RequestBody PasswordChangeRequest req) {
        userService.changePassword(me.id(), req.currentPassword(), req.newPassword());
        return ResponseEntity.noContent().build();
    }

    @PatchMapping("/me/settings")
    public UserResponse settings(@AuthenticationPrincipal UserPrincipal me, @RequestBody NotificationSettings req) {
        return userService.updateSettings(me.id(), req);
    }

    @DeleteMapping("/me")
    public ResponseEntity<Void> withdraw(@AuthenticationPrincipal UserPrincipal me) {
        userService.withdraw(me.id());
        return ResponseEntity.noContent().build();
    }
}
