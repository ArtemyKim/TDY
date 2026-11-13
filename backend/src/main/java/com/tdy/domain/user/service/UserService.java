package com.tdy.domain.user.service;

import java.util.regex.Pattern;

import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.tdy.domain.user.dto.NotificationSettings;
import com.tdy.domain.user.dto.User;
import com.tdy.domain.user.dto.UserResponse;
import com.tdy.domain.user.mapper.UserMapper;
import com.tdy.global.exception.BusinessException;
import com.tdy.global.exception.ErrorCode;

/**
 * 사용자 조회/설정 변경/탈퇴 서비스 (FR-08, NFR-03, NFR-07, API.md §1).
 * 비밀번호 규칙(8자 이상 + 영문 + 숫자 + 특수문자)과 아이디 규칙(영문·숫자 4~16자)의 서버측 검사도 여기 둔다.
 */
@Service
public class UserService {

    /** 비밀번호 규칙: 팀 결정(2026-10)으로 복잡도 제약 없음 — 공백 아닌 1자 이상, 72자 이하(BCrypt 한계) */
    public static final Pattern PASSWORD_RULE = Pattern.compile("^\\S{1,72}$");
    /** 영문·숫자 4~16자 */
    public static final Pattern LOGIN_ID_RULE = Pattern.compile("^[A-Za-z0-9]{4,16}$");

    private final UserMapper userMapper;
    private final PasswordEncoder passwordEncoder;

    public UserService(UserMapper userMapper, PasswordEncoder passwordEncoder) {
        this.userMapper = userMapper;
        this.passwordEncoder = passwordEncoder;
    }

    public static void checkPasswordRule(String password) {
        if (password == null || !PASSWORD_RULE.matcher(password).matches()) {
            throw new BusinessException(ErrorCode.VALIDATION_ERROR, "비밀번호를 입력해 주세요 (공백 없이 72자 이하).");
        }
    }

    public static void checkLoginIdRule(String loginId) {
        if (loginId == null || !LOGIN_ID_RULE.matcher(loginId).matches()) {
            throw new BusinessException(ErrorCode.VALIDATION_ERROR, "아이디는 영문·숫자 4~16자입니다.");
        }
    }

    public User getById(long id) {
        User u = userMapper.findById(id);
        if (u == null) throw new BusinessException(ErrorCode.USER_NOT_FOUND);
        return u;
    }

    public UserResponse me(long id) {
        return getById(id).toResponse();
    }

    @Transactional
    public UserResponse changeNickname(long id, String nickname) {
        getById(id);
        String n = nickname == null ? "" : nickname.trim();
        if (n.length() < 2 || n.length() > 10) throw new BusinessException(ErrorCode.VALIDATION_ERROR, "닉네임은 2~10자입니다.");
        userMapper.updateNickname(id, n);
        return me(id);
    }

    /** 현재 비밀번호가 틀리면 INVALID_CREDENTIALS (API.md §1) */
    @Transactional
    public void changePassword(long id, String currentPassword, String newPassword) {
        User u = getById(id);
        if (!passwordEncoder.matches(currentPassword, u.getPasswordHash())) {
            throw new BusinessException(ErrorCode.INVALID_CREDENTIALS, "현재 비밀번호가 올바르지 않습니다.");
        }
        checkPasswordRule(newPassword);
        userMapper.updatePassword(id, passwordEncoder.encode(newPassword));
    }

    /** 부분 갱신: 본문에 있는 항목만 바꾸고 나머지는 기존 값 유지 */
    @Transactional
    public UserResponse updateSettings(long id, NotificationSettings in) {
        User u = getById(id);
        if (in != null) {
            if (in.push() != null) u.setSetPush(in.push());
            if (in.departAlarm() != null) u.setSetDepartAlarm(in.departAlarm());
            if (in.boardingCheck() != null) u.setSetBoardingCheck(in.boardingCheck());
            if (in.alightAlarm() != null) u.setSetAlightAlarm(in.alightAlarm());
        }
        userMapper.updateSettings(u);
        return me(id);
    }

    /** 회원탈퇴: users 행을 지우면 FK ON DELETE CASCADE 로 루틴·즐겨찾기·최근검색·푸시구독·채팅닉네임이 모두 삭제된다 (NFR-07). */
    @Transactional
    public void withdraw(long id) {
        getById(id);
        userMapper.deleteById(id);
    }
}
