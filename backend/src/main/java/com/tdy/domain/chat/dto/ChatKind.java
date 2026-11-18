package com.tdy.domain.chat.dto;

/**
 * 글 종류와 유효시간 (API.md §12). 버스 정보는 몇 분 만에 바뀌므로 종류마다 유효시간이 다르다.
 * 지난 글은 화면에서 흐려지고 "지난 정보" 가 붙으며, 👍 을 더 받을 수 없다.
 *
 * 도움 알림·광고 제거권 집계는 종류를 가리지 않는다 — 좋은 제보를 직접 써도 손해 보지 않아야 하고,
 * 잡담은 👍 를 못 받으므로 저절로 걸러진다. 종류는 **유효시간만** 정한다.
 */
public enum ChatKind {
    /** 버스 통과 ("방금 ○○번 지나갔어요") */
    PASS(3, "버스 통과"),
    /** 탑승 후 잔여좌석 ("○○번 만석이에요") */
    SEAT(5, "잔여좌석"),
    /** 혼잡도 ("정류장에 사람이 많아요", "○○번 줄이 길어요") */
    CROWD(10, "혼잡도"),
    /**
     * 직접 쓴 정보글 — 쓴 사람이 "정보글" 을 고른 경우.
     * 원탭 문구와 달리 무엇을 적었는지 모르므로 종류를 더 나누지 않고 유효시간 하나로 본다
     * (10분 = 혼잡도와 같은 값. 초기값이고 베타 운영 후 조정한다)
     */
    INFO(10, "정보글"),
    /** 자유글 — 유효시간은 글 보관 시간(24시간)과 같고, 지나면 삭제된다 */
    FREE(24 * 60, "일반글");

    private final int validMin;
    private final String label;

    ChatKind(int validMin, String label) {
        this.validMin = validMin;
        this.label = label;
    }

    /** 이 종류의 유효시간(분) */
    public int getValidMin() { return validMin; }

    /** 직접 쓸 때 고르는 칩에 보여 줄 이름 */
    public String getLabel() { return label; }

    /** DB 문자열 → enum. 모르는 값은 자유글로 본다 */
    public static ChatKind of(String name) {
        if (name == null) return FREE;
        try {
            return valueOf(name);
        } catch (IllegalArgumentException e) {
            return FREE;
        }
    }
}
