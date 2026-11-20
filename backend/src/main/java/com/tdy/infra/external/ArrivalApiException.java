package com.tdy.infra.external;

/**
 * 도착정보 API 호출 실패. 다른 값으로 대신 계산하지 않고 "도착 정보 없음" 으로 보여 주되,
 * 왜 실패했는지(한도 초과 · 미등록 키 · 그 밖의 오류)는 구분해서 남긴다.
 */
public class ArrivalApiException extends RuntimeException {

    public enum Reason {
        /** 일일 호출 한도 초과 (경기 HTTP 429 · 코드 22, 서울 HTTP 401 "서비스 요청제한 횟수 초과") */
        QUOTA_EXCEEDED,
        /** 이 키로 활용신청하지 않은 서비스 (경기 HTTP 403 · 코드 30, 서울 HTTP 401 "등록되지 않은 서비스키") */
        KEY_NOT_REGISTERED,
        /** 그 밖의 오류 (응답 없음, 형식 오류, 서버 오류) */
        API_ERROR
    }

    private final Reason reason;

    public ArrivalApiException(Reason reason, String message, Throwable cause) {
        super(message, cause);
        this.reason = reason;
    }

    public Reason getReason() { return reason; }

    /** HTTP 상태와 응답 본문으로 실패 사유를 가른다 (2026-11-19 실제 오류 응답 기준) */
    public static Reason reasonOf(int httpStatus, String body) {
        String b = body == null ? "" : body;
        if (httpStatus == 429 || b.contains("LIMITED_NUMBER_OF_SERVICE_REQUESTS") || b.contains("요청제한 횟수 초과")) {
            return Reason.QUOTA_EXCEEDED;
        }
        if (b.contains("SERVICE_KEY_IS_NOT_REGISTERED") || b.contains("등록되지 않은")) return Reason.KEY_NOT_REGISTERED;
        return Reason.API_ERROR;
    }
}
