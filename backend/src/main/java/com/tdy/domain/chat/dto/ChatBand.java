package com.tdy.domain.chat.dto;

/**
 * 신뢰도 구간 (API.md §12). 혜택·제한만 정하고 글 순서에는 영향을 주지 않는다.
 * 모두 50(NORMAL)에서 시작한다.
 */
public enum ChatBand {
    /** 80~100 — 닉네임 옆 ✓ */
    VERIFIED,
    /** 50~79 — 일반 */
    NORMAL,
    /** 30~49 — 자유글 하루 3개, 글을 접어서 표시, 광고 제거권 집계 제외 */
    LIMITED,
    /** 0~29 — 칩 제보만 가능 (자유글 불가). 맞는 제보로 다시 올라올 길은 남겨 둔다 */
    CHIP_ONLY;

    public static ChatBand of(int score) {
        if (score >= 80) return VERIFIED;
        if (score >= 50) return NORMAL;
        if (score >= 30) return LIMITED;
        return CHIP_ONLY;
    }
}
