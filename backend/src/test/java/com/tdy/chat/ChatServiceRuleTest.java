package com.tdy.chat;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;

import org.junit.jupiter.api.Test;

import com.tdy.domain.chat.service.ChatService;
import com.tdy.global.config.TdyProperties;
import com.tdy.global.exception.BusinessException;
import com.tdy.global.exception.ErrorCode;

/** 익명 메신저 입력 보안 처리·도배 방지 테스트 (DB 없이 순수 로직만). API.md §12 */
class ChatServiceRuleTest {

    /** 매퍼는 쓰지 않는 규칙만 검사하므로 null 로 둔다 */
    private static ChatService service(int minIntervalSeconds, int maxPerMinute, int sameContentSeconds) {
        TdyProperties props = new TdyProperties();
        props.getChat().setMinIntervalSeconds(minIntervalSeconds);
        props.getChat().setMaxPerMinute(maxPerMinute);
        props.getChat().setSameContentSeconds(sameContentSeconds);
        return new ChatService(null, null, props);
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

    @Test
    void 연속으로_보내면_CHAT_TOO_FAST() {
        ChatService s = service(3, 10, 60); // 최소 간격 3초
        s.checkRate(1L, "자리 있어요");
        BusinessException e = assertThrows(BusinessException.class, () -> s.checkRate(1L, "거의 만석이에요"));
        assertEquals(ErrorCode.CHAT_TOO_FAST, e.getErrorCode());
    }

    @Test
    void 같은_내용을_다시_보내면_CHAT_TOO_FAST() {
        ChatService s = service(0, 10, 60); // 간격 제한은 끄고 같은 내용만 검사
        s.checkRate(1L, "자리 있어요");
        BusinessException e = assertThrows(BusinessException.class, () -> s.checkRate(1L, "자리 있어요"));
        assertEquals(ErrorCode.CHAT_TOO_FAST, e.getErrorCode());
    }

    @Test
    void 분당_건수를_넘으면_CHAT_TOO_FAST() {
        ChatService s = service(0, 3, 0); // 분당 3건, 나머지 제한 없음
        s.checkRate(1L, "1");
        s.checkRate(1L, "2");
        s.checkRate(1L, "3");
        BusinessException e = assertThrows(BusinessException.class, () -> s.checkRate(1L, "4"));
        assertEquals(ErrorCode.CHAT_TOO_FAST, e.getErrorCode());
    }

    @Test
    void 사용자가_다르면_서로_영향을_주지_않는다() {
        ChatService s = service(3, 10, 60);
        s.checkRate(1L, "자리 있어요");
        assertDoesNotThrow(() -> s.checkRate(2L, "자리 있어요"));
    }
}
