package com.tdy.domain.chat.service;

import java.util.List;

import com.tdy.domain.chat.dto.ChatKind;
import com.tdy.domain.chat.dto.ChatTemplate;
import com.tdy.domain.chat.dto.ChatWriteOptions;

/**
 * 원탭 메시지 문구 목록 — **서버가 소유한다** (API.md §12).
 *
 * 왜 서버인가: "신뢰도 0~29 는 칩 제보만 가능", "30~49 는 자유글 하루 3개" 를 서버에서 막으려면
 * 서버가 글 내용이 칩 문구인지 자유글인지 알아야 한다. 프론트가 종류를 보내면 위조할 수 있으므로
 * 글 내용을 이 목록과 맞춰 서버가 스스로 정한다 ({@link #kindOf}).
 *
 * needsRoute 문구는 그 정류장의 광역(EXPRESS) 노선을 고른 뒤 "{번호}번 {문구}" 로 전송된다.
 */
public final class ChatTemplates {

    /** 노선을 고른 문구의 형태: "1004번 만석이에요" */
    private static final String ROUTE_SUFFIX = "번 ";

    private static final List<ChatTemplate> ALL = List.of(
            new ChatTemplate(ChatKind.CROWD, "정류장에 사람이 많아요", false),
            new ChatTemplate(ChatKind.CROWD, "정류장이 한산해요", false),
            new ChatTemplate(ChatKind.SEAT, "만석이에요", true),
            new ChatTemplate(ChatKind.CROWD, "줄이 길어요", true),
            new ChatTemplate(ChatKind.PASS, "방금 지나갔어요", true));

    private ChatTemplates() {}

    /**
     * 직접 쓸 때 고르는 종류 — 첫 번째가 기본값.
     * 둘로만 나눈다: 쓴 사람에게 "혼잡도냐 좌석이냐" 를 묻는 것은 번거롭고, 서버는 어차피 내용을 모르므로
     * 유효시간이 걸리는지(정보글) 아닌지(일반글)만 정하면 된다.
     * 원탭 문구는 무엇을 적었는지 서버가 아니까 PASS·SEAT·CROWD 로 더 정확하게 나뉜다
     */
    private static final List<ChatKind> KINDS = List.of(ChatKind.FREE, ChatKind.INFO);

    /** 프론트에 내려줄 원탭 문구 목록 (종류·유효시간·노선 선택 여부 포함) */
    public static List<ChatTemplate> all() {
        return ALL;
    }

    /** 글쓰기 화면이 필요로 하는 것 — 종류 칩 + 원탭 문구 */
    public static ChatWriteOptions writeOptions() {
        return new ChatWriteOptions(KINDS.stream().map(ChatWriteOptions.KindOption::of).toList(), ALL);
    }

    /** 글 내용으로 종류를 정한다. 원탭 문구와 맞지 않으면 자유글 (유효시간을 모르므로) */
    public static ChatKind kindOf(String content) {
        ChatKind k = matched(content);
        return k == null ? ChatKind.FREE : k;
    }

    /**
     * 원탭 문구와 글자가 같으면 그 종류, 아니면 **null = 직접 쓴 글**.
     * - 노선이 없는 문구: 내용이 문구와 정확히 같을 때
     * - 노선을 고르는 문구: "{노선번호}번 {문구}" 형태일 때 (노선번호에 공백은 없다)
     *
     * 직접 쓴 글은 종류를 쓴 사람이 고르지만, **자유글 제한(하루 3개·신뢰도 0~29 금지)은 이 판정으로** 건다.
     * 그래야 종류를 바꿔 제한을 피할 수 없다.
     */
    public static ChatKind matched(String content) {
        if (content == null || content.isBlank()) return null;
        String s = content.trim();
        for (ChatTemplate t : ALL) {
            if (!t.needsRoute()) {
                if (s.equals(t.label())) return t.kind();
                continue;
            }
            String tail = ROUTE_SUFFIX + t.label();
            if (s.endsWith(tail)) {
                String number = s.substring(0, s.length() - tail.length());
                if (!number.isBlank() && !number.contains(" ")) return t.kind();
            }
        }
        return null;
    }
}
