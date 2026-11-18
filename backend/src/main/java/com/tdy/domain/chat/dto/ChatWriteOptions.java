package com.tdy.domain.chat.dto;

import java.util.List;

/**
 * GET /chat/templates 응답 (API.md §12) — 글을 쓸 때 화면이 필요로 하는 것 두 가지.
 *
 * @param kinds     직접 쓸 때 고르는 종류 (유효시간을 정한다). 첫 번째가 기본값(일반글)
 * @param templates 원탭 메시지 문구
 */
public record ChatWriteOptions(List<KindOption> kinds, List<ChatTemplate> templates) {

    /** 종류 칩 하나 — { kind, label, validMin } */
    public record KindOption(ChatKind kind, String label, int validMin) {
        public static KindOption of(ChatKind k) {
            return new KindOption(k, k.getLabel(), k.getValidMin());
        }
    }
}
