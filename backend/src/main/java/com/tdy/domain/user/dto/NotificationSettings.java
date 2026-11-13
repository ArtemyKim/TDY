package com.tdy.domain.user.dto;

/**
 * 사용자 알림 설정 (API.md §1 User.settings). PATCH /users/me/settings 의 부분 갱신 본문으로도 쓰이므로 모두 Boolean(null 허용).
 * push=false 면 서버 푸시(출발·탑승확인·이례상황)를 전부 보내지 않는다 (RoutineScheduler).
 */
public record NotificationSettings(Boolean push, Boolean departAlarm, Boolean boardingCheck, Boolean alightAlarm) {
}
