package com.tdy.domain.chat.dto;

/** STOMP /app/chat 전송 본문 (API.md §12): { stopId, content, lat, lng }. lat/lng 로 정류장 100m 검증. */
public record ChatSendRequest(String stopId, String content, Double lat, Double lng) {
}
