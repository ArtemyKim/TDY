package com.tdy.global.exception;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.validation.FieldError;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

/**
 * 전역 예외 처리기. 모든 오류를 { code, message } JSON 으로 통일한다 (API.md).
 * - BusinessException → ErrorCode 의 HTTP 상태
 * - @Valid 실패/파라미터 누락 → VALIDATION_ERROR (400)
 * - 그 밖의 예외 → INTERNAL_ERROR (500) + 서버 로그
 */
@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    @ExceptionHandler(BusinessException.class)
    public ResponseEntity<ErrorResponse> handleBusiness(BusinessException e) {
        ErrorCode code = e.getErrorCode();
        return ResponseEntity.status(code.getStatus()).body(ErrorResponse.of(code, e.getMessage()));
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ErrorResponse> handleValidation(MethodArgumentNotValidException e) {
        StringBuilder sb = new StringBuilder();
        for (FieldError fe : e.getBindingResult().getFieldErrors()) {
            if (sb.length() > 0) sb.append(", ");
            sb.append(fe.getField()).append(": ").append(fe.getDefaultMessage());
        }
        String msg = sb.length() > 0 ? sb.toString() : ErrorCode.VALIDATION_ERROR.getMessage();
        return ResponseEntity.badRequest().body(ErrorResponse.of(ErrorCode.VALIDATION_ERROR, msg));
    }

    @ExceptionHandler({ MissingServletRequestParameterException.class, MethodArgumentTypeMismatchException.class,
            org.springframework.http.converter.HttpMessageNotReadableException.class })
    public ResponseEntity<ErrorResponse> handleBadRequest(Exception e) {
        return ResponseEntity.badRequest().body(ErrorResponse.of(ErrorCode.VALIDATION_ERROR, e.getMessage()));
    }

    @ExceptionHandler(AccessDeniedException.class)
    public ResponseEntity<ErrorResponse> handleAccessDenied(AccessDeniedException e) {
        return ResponseEntity.status(ErrorCode.FORBIDDEN.getStatus()).body(ErrorResponse.of(ErrorCode.FORBIDDEN));
    }

    @ExceptionHandler(NoResourceFoundException.class)
    public ResponseEntity<ErrorResponse> handleNoResource(NoResourceFoundException e) {
        return ResponseEntity.status(404).body(ErrorResponse.of(ErrorCode.NOT_FOUND, "경로를 찾을 수 없습니다: " + e.getResourcePath()));
    }

    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    public ResponseEntity<ErrorResponse> handleMethod(HttpRequestMethodNotSupportedException e) {
        return ResponseEntity.status(405).body(ErrorResponse.of(ErrorCode.VALIDATION_ERROR, e.getMessage()));
    }

    /**
     * 클라이언트가 먼저 연결을 끊은 경우 (SSE 구독 중 화면 이동·새로고침, 탭 닫기). 서버 잘못이 아니고 응답을 보낼 상대도 없으므로
     * ERROR 스택 대신 DEBUG 한 줄만 남긴다. SseHub.publish 는 이미 끊긴 구독을 제거했고, Spring 이 그 SSE 요청의 비동기 오류를
     * 여기로 보내기 때문에 "처리되지 않은 예외" 로 보였던 것. (Windows: "현재 연결은 사용자의 호스트 시스템의 소프트웨어의 의해 중단되었습니다",
     *  Linux/Mac: "Broken pipe" / "Connection reset by peer")
     */
    @ExceptionHandler({ java.io.IOException.class, org.springframework.web.context.request.async.AsyncRequestNotUsableException.class })
    public ResponseEntity<Void> handleClientAbort(Exception e) {
        log.debug("클라이언트가 연결을 끊음: {}", e.getMessage());
        return null; // 이미 끊긴 연결 — 응답을 쓰지 않는다
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ErrorResponse> handleEtc(Exception e) {
        log.error("처리되지 않은 예외", e);
        return ResponseEntity.status(500).body(ErrorResponse.of(ErrorCode.INTERNAL_ERROR));
    }
}
