package com.tdy.global.exception;

import org.springframework.http.HttpStatus;

/**
 * API 오류 코드 (API.md §13). 응답 본문은 { "code": "...", "message": "..." } 형식.
 */
public enum ErrorCode {
    ROUTE_NOT_FOUND(HttpStatus.NOT_FOUND, "노선을 찾을 수 없습니다."),
    STOP_NOT_FOUND(HttpStatus.NOT_FOUND, "정류장을 찾을 수 없습니다."),
    STATION_NOT_FOUND(HttpStatus.NOT_FOUND, "역을 찾을 수 없습니다."),
    USER_NOT_FOUND(HttpStatus.NOT_FOUND, "사용자를 찾을 수 없습니다."),
    ROUTINE_NOT_FOUND(HttpStatus.NOT_FOUND, "루틴을 찾을 수 없습니다."),
    FAVORITE_NOT_FOUND(HttpStatus.NOT_FOUND, "즐겨찾기를 찾을 수 없습니다."),
    SCHEDULE_NOT_FOUND(HttpStatus.NOT_FOUND, "일정을 찾을 수 없습니다."),
    NOT_FOUND(HttpStatus.NOT_FOUND, "대상을 찾을 수 없습니다."),
    DUPLICATE_LOGIN_ID(HttpStatus.CONFLICT, "이미 사용 중인 아이디입니다."),
    DUPLICATE_FAVORITE(HttpStatus.CONFLICT, "이미 즐겨찾기에 있습니다."),
    INVALID_CREDENTIALS(HttpStatus.UNAUTHORIZED, "아이디 또는 비밀번호가 올바르지 않습니다."),
    ROUTINE_NO_ROUTE(HttpStatus.BAD_REQUEST, "두 정류장을 모두 지나는 노선이 아닙니다."),
    KAKAO_LOGIN_FAILED(HttpStatus.BAD_REQUEST, "카카오 로그인에 실패했습니다."),
    TOKEN_EXPIRED(HttpStatus.BAD_REQUEST, "토큰이 유효하지 않거나 만료되었습니다."),
    UNAUTHORIZED(HttpStatus.UNAUTHORIZED, "로그인이 필요합니다."),
    FORBIDDEN(HttpStatus.FORBIDDEN, "권한이 없습니다."),
    CHAT_TOO_FAR(HttpStatus.BAD_REQUEST, "정류장에서 100m 이내에서만 글을 쓸 수 있습니다."),
    CHAT_TOO_FAST(HttpStatus.TOO_MANY_REQUESTS, "메시지를 너무 자주 보내고 있어요. 잠시 후 다시 시도해 주세요."),
    CHAT_WRITE_BLOCKED(HttpStatus.TOO_MANY_REQUESTS, "같은 내용을 반복해서 올려 잠시 글쓰기가 제한됐어요."),
    CHAT_FREE_LIMIT(HttpStatus.FORBIDDEN, "지금은 원탭 제보만 올릴 수 있어요."),
    CHAT_LIKE_NOT_ALLOWED(HttpStatus.BAD_REQUEST, "이 글에는 도움됐어요를 누를 수 없어요."),
    VALIDATION_ERROR(HttpStatus.BAD_REQUEST, "입력값이 올바르지 않습니다."),
    INTERNAL_ERROR(HttpStatus.INTERNAL_SERVER_ERROR, "서버 오류가 발생했습니다.");

    private final HttpStatus status;
    private final String message;

    ErrorCode(HttpStatus status, String message) {
        this.status = status;
        this.message = message;
    }

    public HttpStatus getStatus() { return status; }
    public String getMessage() { return message; }
}
