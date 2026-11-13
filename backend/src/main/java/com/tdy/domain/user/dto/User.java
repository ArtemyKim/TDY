package com.tdy.domain.user.dto;

import java.time.OffsetDateTime;

/**
 * users 테이블 한 행 (FR-08, DB.md). MyBatis 결과 매핑용 POJO.
 * set_* 컬럼은 알림 설정(API.md §1 settings). API 응답에는 passwordHash 를 내보내지 않도록 UserResponse 로 변환해서 쓴다.
 */
public class User {
    private Long id;
    private String loginId;
    private String passwordHash;
    private String email;
    private String nickname;
    private String role;
    private Boolean agreeLocation;
    private Boolean setPush;
    private Boolean setDepartAlarm;
    private Boolean setBoardingCheck;
    private Boolean setAlightAlarm;
    private OffsetDateTime createdAt;

    public UserResponse toResponse() {
        return new UserResponse(id, loginId, nickname, email, role, settings());
    }

    public NotificationSettings settings() {
        return new NotificationSettings(nz(setPush), nz(setDepartAlarm), nz(setBoardingCheck), nz(setAlightAlarm));
    }

    /** DB 기본값 true 와 맞추기 위해 null 은 true 로 본다 */
    private static boolean nz(Boolean b) { return b == null || b; }

    public boolean pushEnabled() { return nz(setPush); }
    public boolean departAlarmEnabled() { return nz(setDepartAlarm); }
    public boolean boardingCheckEnabled() { return nz(setBoardingCheck); }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public String getLoginId() { return loginId; }
    public void setLoginId(String loginId) { this.loginId = loginId; }
    public String getPasswordHash() { return passwordHash; }
    public void setPasswordHash(String passwordHash) { this.passwordHash = passwordHash; }
    public String getEmail() { return email; }
    public void setEmail(String email) { this.email = email; }
    public String getNickname() { return nickname; }
    public void setNickname(String nickname) { this.nickname = nickname; }
    public String getRole() { return role; }
    public void setRole(String role) { this.role = role; }
    public Boolean getAgreeLocation() { return agreeLocation; }
    public void setAgreeLocation(Boolean agreeLocation) { this.agreeLocation = agreeLocation; }
    public Boolean getSetPush() { return setPush; }
    public void setSetPush(Boolean setPush) { this.setPush = setPush; }
    public Boolean getSetDepartAlarm() { return setDepartAlarm; }
    public void setSetDepartAlarm(Boolean setDepartAlarm) { this.setDepartAlarm = setDepartAlarm; }
    public Boolean getSetBoardingCheck() { return setBoardingCheck; }
    public void setSetBoardingCheck(Boolean setBoardingCheck) { this.setBoardingCheck = setBoardingCheck; }
    public Boolean getSetAlightAlarm() { return setAlightAlarm; }
    public void setSetAlightAlarm(Boolean setAlightAlarm) { this.setAlightAlarm = setAlightAlarm; }
    public OffsetDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(OffsetDateTime createdAt) { this.createdAt = createdAt; }
}
