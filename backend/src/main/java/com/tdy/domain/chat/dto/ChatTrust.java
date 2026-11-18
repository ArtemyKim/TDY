package com.tdy.domain.chat.dto;

import java.time.LocalDate;
import java.time.OffsetDateTime;

/**
 * chat_trust 한 행 — 신뢰도(0~100, 시작 50)와 제재·회복 기록. 사용자에게 점수는 보여 주지 않는다.
 * 구간은 {@link ChatBand} 가 정하고, 점수는 쓸 수 있는 기능과 글 표시 방식만 바꾼다 (글 순서는 항상 최신순).
 */
public class ChatTrust {
    private Long userId;
    private int score = 50;
    /** 도배 제재로 글쓰기가 막히는 시각까지 */
    private OffsetDateTime writeBlockUntil;
    /** 마지막 패널티 시각 — 이 뒤로 7일을 넘기면 +3 (주간 배치) */
    private OffsetDateTime lastPenaltyAt;
    /** 회복 +1 의 하루 상한(+5) 계산용 */
    private LocalDate recoveredOn;
    private int recoveredToday;
    /** 주간 요약("이번 주 제보 n건")용 — 글은 24시간 뒤 삭제되므로 센 값을 보관한다 */
    private LocalDate weekStart;
    private int weekPosts;

    public Long getUserId() { return userId; }
    public void setUserId(Long userId) { this.userId = userId; }
    public int getScore() { return score; }
    public void setScore(int score) { this.score = score; }
    public OffsetDateTime getWriteBlockUntil() { return writeBlockUntil; }
    public void setWriteBlockUntil(OffsetDateTime writeBlockUntil) { this.writeBlockUntil = writeBlockUntil; }
    public OffsetDateTime getLastPenaltyAt() { return lastPenaltyAt; }
    public void setLastPenaltyAt(OffsetDateTime lastPenaltyAt) { this.lastPenaltyAt = lastPenaltyAt; }
    public LocalDate getRecoveredOn() { return recoveredOn; }
    public void setRecoveredOn(LocalDate recoveredOn) { this.recoveredOn = recoveredOn; }
    public int getRecoveredToday() { return recoveredToday; }
    public void setRecoveredToday(int recoveredToday) { this.recoveredToday = recoveredToday; }
    public LocalDate getWeekStart() { return weekStart; }
    public void setWeekStart(LocalDate weekStart) { this.weekStart = weekStart; }
    public int getWeekPosts() { return weekPosts; }
    public void setWeekPosts(int weekPosts) { this.weekPosts = weekPosts; }

    /** 신뢰도 구간 */
    public ChatBand band() {
        return ChatBand.of(score);
    }
}
