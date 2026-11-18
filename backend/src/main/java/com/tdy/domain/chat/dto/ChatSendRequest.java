package com.tdy.domain.chat.dto;

/**
 * STOMP /app/chat 전송 본문 (API.md §12): { stopId, content, kind, lat, lng }. lat/lng 로 정류장 100m 검증.
 *
 * kind 는 **직접 쓴 글일 때 쓴 사람이 고른 종류**(PASS·SEAT·CROWD·FREE, 없으면 FREE)다 — 유효시간을 정한다.
 * 원탭 문구와 글자가 같으면 서버가 그 문구의 종류로 덮어쓴다. 종류를 바꿔 자유글 제한을 피할 수는 없다
 * (제한은 "직접 쓴 글인가" 로 따로 본다).
 */
public record ChatSendRequest(String stopId, String content, String kind, Double lat, Double lng) {
}
