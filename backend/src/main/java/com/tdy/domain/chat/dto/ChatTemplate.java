package com.tdy.domain.chat.dto;

/**
 * 원탭 메시지 문구 한 개 (GET /chat/templates, API.md §12).
 * needsRoute 면 프론트가 그 정류장의 광역 노선을 먼저 고르고 "{번호}번 {label}" 로 보낸다.
 * validMin 은 이 문구로 올린 글의 유효시간(분) — 화면이 "지난 정보" 로 흐리게 바꾸는 기준.
 */
public record ChatTemplate(ChatKind kind, String label, boolean needsRoute, int validMin) {

    public ChatTemplate(ChatKind kind, String label, boolean needsRoute) {
        this(kind, label, needsRoute, kind.getValidMin());
    }
}
