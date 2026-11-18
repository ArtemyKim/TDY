package com.tdy.chat;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

import com.tdy.domain.chat.dto.ChatBand;
import com.tdy.domain.chat.dto.ChatKind;
import com.tdy.domain.chat.service.ChatService;
import com.tdy.domain.chat.service.ChatTemplates;
import com.tdy.global.config.TdyProperties;
import com.tdy.global.exception.BusinessException;
import com.tdy.global.exception.ErrorCode;

/** 익명 메신저 입력 보안 처리·도배 방지 테스트 (DB 없이 순수 로직만). API.md §12 */
class ChatServiceRuleTest {

    /** 매퍼·신뢰도·푸시는 쓰지 않는 규칙만 검사하므로 null 로 둔다 */
    private static ChatService service(int minIntervalSeconds, int maxPerMinute, int sameContentSeconds) {
        TdyProperties props = new TdyProperties();
        props.getChat().setMinIntervalSeconds(minIntervalSeconds);
        props.getChat().setMaxPerMinute(maxPerMinute);
        props.getChat().setSameContentSeconds(sameContentSeconds);
        return new ChatService(null, null, props, null, null);
    }

    @Test
    void 스크립트_태그는_전각으로_바뀌고_제어문자는_지워진다() {
        String out = ChatService.sanitize("  <script>alert(1)</script>\t 자리 있어요  ");
        assertFalse(out.contains("<"));
        assertFalse(out.contains(">"));
        assertFalse(out.contains("\t"));
        assertEquals("＜script＞alert(1)＜/script＞ 자리 있어요", out);
    }

    @Test
    void 공백만_있으면_빈_문자열() {
        assertEquals("", ChatService.sanitize("   \n  "));
        assertEquals("", ChatService.sanitize(null));
    }

    private static final String STOP_A = "121000214"; // 양재역
    private static final String STOP_B = "121900031"; // 양재역7번출구 (56m 떨어진 다른 정류장)

    @Test
    void 연속으로_보내면_CHAT_TOO_FAST() {
        ChatService s = service(3, 10, 60); // 최소 간격 3초
        s.checkRate(1L, STOP_A, "자리 있어요");
        BusinessException e = assertThrows(BusinessException.class, () -> s.checkRate(1L, STOP_A, "거의 만석이에요"));
        assertEquals(ErrorCode.CHAT_TOO_FAST, e.getErrorCode());
    }

    @Test
    void 같은_정류장에_같은_내용을_다시_보내면_CHAT_TOO_FAST() {
        ChatService s = service(0, 10, 60); // 간격 제한은 끄고 같은 내용만 검사
        s.checkRate(1L, STOP_A, "자리 있어요");
        BusinessException e = assertThrows(BusinessException.class, () -> s.checkRate(1L, STOP_A, "자리 있어요"));
        assertEquals(ErrorCode.CHAT_TOO_FAST, e.getErrorCode());
    }

    /** 원탭 문구는 고정이라, 옆 정류장으로 옮겨서 같은 문구를 보내는 것까지 막으면 안 된다 */
    @Test
    void 정류장이_다르면_같은_내용도_보낼_수_있다() {
        ChatService s = service(0, 10, 60);
        s.checkRate(1L, STOP_A, "정류장이 한산해요");
        assertDoesNotThrow(() -> s.checkRate(1L, STOP_B, "정류장이 한산해요"));
    }

    @Test
    void 분당_건수를_넘으면_CHAT_TOO_FAST() {
        ChatService s = service(0, 3, 0); // 분당 3건, 나머지 제한 없음
        s.checkRate(1L, STOP_A, "1");
        s.checkRate(1L, STOP_A, "2");
        s.checkRate(1L, STOP_A, "3");
        BusinessException e = assertThrows(BusinessException.class, () -> s.checkRate(1L, STOP_A, "4"));
        assertEquals(ErrorCode.CHAT_TOO_FAST, e.getErrorCode());
    }

    @Test
    void 사용자가_다르면_서로_영향을_주지_않는다() {
        ChatService s = service(3, 10, 60);
        s.checkRate(1L, STOP_A, "자리 있어요");
        assertDoesNotThrow(() -> s.checkRate(2L, STOP_A, "자리 있어요"));
    }

    /** 같은 내용 5분 안 3회 = 도배 → 신뢰도 제재 대상(true). 2회까지는 아니다 */
    @Test
    void 같은_내용을_5분_안에_세_번째로_보내면_도배() {
        ChatService s = service(0, 10, 0); // 간격·같은 내용 60초 제한은 끄고 도배만 본다
        assertFalse(s.checkRate(1L, STOP_A, "정류장이 한산해요"));
        assertFalse(s.checkRate(1L, STOP_A, "정류장이 한산해요"));
        assertTrue(s.checkRate(1L, STOP_A, "정류장이 한산해요"));
    }

    /** 도배 판정도 내용·정류장 단위 — 다른 문구를 섞어 보내는 것은 도배가 아니다 */
    @Test
    void 내용이_다르면_도배가_아니다() {
        ChatService s = service(0, 10, 0);
        assertFalse(s.checkRate(1L, STOP_A, "정류장에 사람이 많아요"));
        assertFalse(s.checkRate(1L, STOP_A, "정류장이 한산해요"));
        assertFalse(s.checkRate(1L, STOP_A, "정류장에 사람이 많아요"));
        assertFalse(s.checkRate(1L, STOP_A, "정류장이 한산해요"));
    }

    // ===== 글 종류 (유효시간·정보성 판정의 기준) =====

    @Test
    void 원탭_문구는_종류가_정해진다() {
        assertEquals(ChatKind.CROWD, ChatTemplates.kindOf("정류장에 사람이 많아요"));
        assertEquals(ChatKind.CROWD, ChatTemplates.kindOf("정류장이 한산해요"));
        assertEquals(ChatKind.SEAT, ChatTemplates.kindOf("1004번 만석이에요"));
        assertEquals(ChatKind.CROWD, ChatTemplates.kindOf("G6005번 줄이 길어요"));
        assertEquals(ChatKind.PASS, ChatTemplates.kindOf("7016번 방금 지나갔어요"));
    }

    @Test
    void 직접_쓴_글은_자유글() {
        assertEquals(ChatKind.FREE, ChatTemplates.kindOf("버스 안 와요"));
        // 노선 번호 자리가 비거나 공백이 끼면 원탭 문구로 보지 않는다 (위장 방지)
        assertEquals(ChatKind.FREE, ChatTemplates.kindOf("번 만석이에요"));
        assertEquals(ChatKind.FREE, ChatTemplates.kindOf("오늘 1004 번 만석이에요"));
        assertEquals(ChatKind.FREE, ChatTemplates.kindOf("정류장이 한산해요!"));
    }

    /**
     * 종류는 쓴 사람이 고르지만, 자유글 제한은 "직접 쓴 글인가" 로 건다.
     * matched 가 null 이면 직접 쓴 글 — 종류를 혼잡도로 골라도 제한은 그대로 걸린다
     */
    @Test
    void 직접_쓴_글은_원탭_문구와_구분된다() {
        assertNull(ChatTemplates.matched("정류장에 사람 별로 없어요"));
        assertNull(ChatTemplates.matched("1004 방금 꽉 차서 갔어요"));
        assertEquals(ChatKind.CROWD, ChatTemplates.matched("정류장이 한산해요"));
        assertEquals(ChatKind.PASS, ChatTemplates.matched("7016번 방금 지나갔어요"));
    }

    @Test
    void 종류마다_유효시간이_다르다() {
        assertEquals(3, ChatKind.PASS.getValidMin());
        assertEquals(5, ChatKind.SEAT.getValidMin());
        assertEquals(10, ChatKind.CROWD.getValidMin());
        assertEquals(24 * 60, ChatKind.FREE.getValidMin());
    }

    // ===== 신뢰도 구간 =====

    @Test
    void 신뢰도_구간_경계() {
        assertEquals(ChatBand.VERIFIED, ChatBand.of(100));
        assertEquals(ChatBand.VERIFIED, ChatBand.of(80));
        assertEquals(ChatBand.NORMAL, ChatBand.of(79));
        assertEquals(ChatBand.NORMAL, ChatBand.of(50)); // 모두 여기서 시작
        assertEquals(ChatBand.LIMITED, ChatBand.of(49));
        assertEquals(ChatBand.LIMITED, ChatBand.of(30));
        assertEquals(ChatBand.CHIP_ONLY, ChatBand.of(29));
        assertEquals(ChatBand.CHIP_ONLY, ChatBand.of(0));
    }
}
