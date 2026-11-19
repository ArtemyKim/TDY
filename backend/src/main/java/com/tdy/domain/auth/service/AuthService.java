package com.tdy.domain.auth.service;

import java.security.SecureRandom;
import java.time.OffsetDateTime;
import java.util.HexFormat;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.tdy.domain.auth.dto.AuthDtos.LoginRequest;
import com.tdy.domain.auth.dto.AuthDtos.LoginResponse;
import com.tdy.domain.auth.dto.AuthDtos.SignupRequest;
import com.tdy.domain.auth.dto.PasswordResetToken;
import com.tdy.domain.auth.mapper.AuthMapper;
import com.tdy.domain.user.dto.User;
import com.tdy.domain.user.mapper.UserMapper;
import com.tdy.domain.user.service.UserService;
import com.tdy.global.exception.BusinessException;
import com.tdy.global.exception.ErrorCode;
import com.tdy.global.security.JwtProvider;

/**
 * 아이디 중복 확인/회원가입/로그인/비밀번호 재설정 (FR-08, NFR-03, API.md §1).
 * - 비밀번호는 BCrypt 해시로 저장, 가입 즉시·로그인 성공 시 JWT 발급.
 * - 비밀번호 재설정: 토큰(30분·1회용)을 DB 에 저장하고 서버 로그에 출력한다 (메일 서버는 추후 연결).
 */
@Service
public class AuthService {

    private static final Logger log = LoggerFactory.getLogger(AuthService.class);
    private static final SecureRandom RANDOM = new SecureRandom();

    private final UserMapper userMapper;
    private final AuthMapper authMapper;
    private final PasswordEncoder passwordEncoder;
    private final JwtProvider jwtProvider;

    public AuthService(UserMapper userMapper, AuthMapper authMapper, PasswordEncoder passwordEncoder, JwtProvider jwtProvider) {
        this.userMapper = userMapper;
        this.authMapper = authMapper;
        this.passwordEncoder = passwordEncoder;
        this.jwtProvider = jwtProvider;
    }

    /** 회원가입 화면 "중복 확인". 형식이 틀린 아이디는 사용 불가로 본다. */
    public boolean isLoginIdAvailable(String loginId) {
        if (loginId == null || !UserService.LOGIN_ID_RULE.matcher(loginId).matches()) return false;
        return userMapper.findByLoginId(loginId) == null;
    }

    /** 가입 즉시 로그인 상태로 돌려준다 (API.md: 201 { accessToken, user }) */
    @Transactional
    public LoginResponse signup(SignupRequest req) {
        UserService.checkLoginIdRule(req.loginId());
        UserService.checkPasswordRule(req.password());
        if (userMapper.findByLoginId(req.loginId()) != null) {
            throw new BusinessException(ErrorCode.DUPLICATE_LOGIN_ID);
        }
        User u = new User();
        u.setLoginId(req.loginId());
        u.setPasswordHash(passwordEncoder.encode(req.password()));
        u.setEmail(req.email().trim());
        // 닉네임은 더 이상 가입 때 받지 않는다 — 비어 오면 아이디를 쓴다 (메신저 닉네임은 날마다 따로 만든다)
        String nick = req.nickname() == null ? "" : req.nickname().trim();
        u.setNickname(nick.isEmpty() ? req.loginId() : nick);
        u.setRole("ROLE_USER");
        u.setAgreeLocation(Boolean.TRUE.equals(req.agreeLocation()));
        userMapper.insert(u);
        User saved = userMapper.findById(u.getId());
        return new LoginResponse(jwtProvider.createToken(saved.getId(), saved.getLoginId(), saved.getRole()), saved.toResponse());
    }

    public LoginResponse login(LoginRequest req) {
        User u = userMapper.findByLoginId(req.loginId());
        // 아이디가 없어도 같은 오류를 내서 아이디 존재 여부를 노출하지 않는다
        if (u == null || !passwordEncoder.matches(req.password(), u.getPasswordHash())) {
            throw new BusinessException(ErrorCode.INVALID_CREDENTIALS);
        }
        String token = jwtProvider.createToken(u.getId(), u.getLoginId(), u.getRole());
        return new LoginResponse(token, u.toResponse());
    }

    /** 재설정 토큰 발급. 아이디·이메일이 맞지 않아도 204 로 응답해 계정 존재 여부를 숨긴다. */
    @Transactional
    public void requestPasswordReset(String loginId, String email) {
        User u = userMapper.findByLoginId(loginId);
        if (u == null || u.getEmail() == null || !u.getEmail().equalsIgnoreCase(email == null ? "" : email.trim())) {
            log.info("[비밀번호 재설정] 아이디/이메일 불일치 요청: {}", loginId);
            return;
        }
        byte[] bytes = new byte[24];
        RANDOM.nextBytes(bytes);
        PasswordResetToken t = new PasswordResetToken();
        t.setUserId(u.getId());
        t.setToken(HexFormat.of().formatHex(bytes));
        t.setExpiresAt(OffsetDateTime.now().plusMinutes(30));
        t.setUsed(false);
        authMapper.insertResetToken(t);
        // TODO(SMTP): 메일 서버 연결 시 여기서 JavaMailSender 로 토큰 링크를 발송한다. 지금은 로그로 대체.
        log.info("[비밀번호 재설정] loginId={} email={} token={} (30분 유효, 1회용) — 메일 서버 연결 전까지 로그로 확인",
                loginId, u.getEmail(), t.getToken());
    }

    /** 토큰이 없거나 만료·사용됐으면 TOKEN_EXPIRED (API.md §13) */
    @Transactional
    public void confirmPasswordReset(String token, String newPassword) {
        PasswordResetToken t = authMapper.findResetToken(token);
        if (t == null || Boolean.TRUE.equals(t.getUsed()) || t.getExpiresAt() == null
                || t.getExpiresAt().isBefore(OffsetDateTime.now())) {
            throw new BusinessException(ErrorCode.TOKEN_EXPIRED);
        }
        UserService.checkPasswordRule(newPassword);
        userMapper.updatePassword(t.getUserId(), passwordEncoder.encode(newPassword));
        authMapper.markTokenUsed(t.getId());
    }
}
