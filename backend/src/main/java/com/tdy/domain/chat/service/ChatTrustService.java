package com.tdy.domain.chat.service;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.OffsetDateTime;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.tdy.domain.chat.dto.ChatBand;
import com.tdy.domain.chat.dto.ChatKind;
import com.tdy.domain.chat.dto.ChatMe;
import com.tdy.domain.chat.dto.ChatTrust;
import com.tdy.domain.chat.mapper.ChatMapper;
import com.tdy.global.common.TimeUtil;
import com.tdy.global.config.TdyProperties;
import com.tdy.global.exception.BusinessException;
import com.tdy.global.exception.ErrorCode;

/**
 * 메신저 신뢰도·광고 제거권 (규칙 문서 "정류장 메신저 참여·신뢰도 규칙", API.md §12).
 *
 * 신뢰도는 보상이 아니라 품질 관리 장치다. 모두 50에서 시작하고, **사용자에게 숫자는 보이지 않는다.**
 * 구간이 정하는 것은 두 가지뿐 — 쓸 수 있는 기능(자유글 한도)과 글 표시 방식(✓·접기).
 * 글 순서는 신뢰도와 상관없이 항상 최신순이다.
 *
 * 수치는 모두 {@code tdy.chat.*} 설정값(초기값)이다.
 */
@Service
public class ChatTrustService {

    /** 모든 계정의 시작 점수 */
    public static final int START_SCORE = 50;

    private final ChatMapper mapper;
    private final TdyProperties props;

    public ChatTrustService(ChatMapper mapper, TdyProperties props) {
        this.mapper = mapper;
        this.props = props;
    }

    private TdyProperties.Chat chat() {
        return props.getChat();
    }

    /** 이번 주 월요일 (주간 요약 기준) */
    public static LocalDate weekStart() {
        return TimeUtil.today().with(DayOfWeek.MONDAY);
    }

    private static OffsetDateTime startOfToday() {
        return TimeUtil.today().atStartOfDay(TimeUtil.SEOUL).toOffsetDateTime();
    }

    private static OffsetDateTime daysAgo(int days) {
        return OffsetDateTime.now().minusDays(days);
    }

    /** 신뢰도 행을 보장하고 돌려준다 (처음 쓰는 사람은 50으로 만든다) */
    @Transactional
    public ChatTrust ensure(long userId) {
        ChatTrust t = mapper.findTrust(userId);
        if (t != null) return t;
        mapper.insertTrustIfAbsent(userId, START_SCORE);
        ChatTrust saved = mapper.findTrust(userId);
        if (saved != null) return saved;
        ChatTrust fallback = new ChatTrust();
        fallback.setUserId(userId);
        fallback.setScore(START_SCORE);
        return fallback;
    }

    /**
     * 글을 쓸 수 있는지 검사한다 (글 저장 전에).
     * - 도배 제재 중이면 남은 시간을 알려 준다
     * - 0~29 는 원탭 문구만 (직접 쓰기 불가)
     * - 30~49 는 직접 쓴 글 하루 {@code free-posts-limited} 개까지
     * 원탭 제보는 어느 구간에서도 막지 않는다 — 맞는 제보로 다시 올라올 길을 남겨 두기 위해.
     *
     * @param typed 직접 쓴 글인가 (원탭 문구와 글자가 다른 글). **고른 종류가 아니라 이 값으로** 제한을 건다 —
     *              그래야 종류를 혼잡도 등으로 바꿔 제한을 피할 수 없다
     * @return 그 사람의 신뢰도 행 (글에 ✓·접기를 붙이는 데 쓴다)
     */
    @Transactional
    public ChatTrust checkWritable(long userId, boolean typed) {
        ChatTrust t = ensure(userId);
        OffsetDateTime until = t.getWriteBlockUntil();
        if (until != null && until.isAfter(OffsetDateTime.now())) {
            long min = Math.max(1, java.time.Duration.between(OffsetDateTime.now(), until).toMinutes() + 1);
            throw new BusinessException(ErrorCode.CHAT_WRITE_BLOCKED,
                    "같은 내용을 반복해서 올려 글쓰기가 제한됐어요. " + min + "분 뒤에 다시 쓸 수 있어요.");
        }
        if (!typed) return t; // 원탭 문구는 항상 가능
        ChatBand band = t.band();
        if (band == ChatBand.CHIP_ONLY) {
            throw new BusinessException(ErrorCode.CHAT_FREE_LIMIT,
                    "지금은 원탭 제보만 올릴 수 있어요. 맞는 제보를 쌓으면 직접 쓸 수 있어요.");
        }
        if (band == ChatBand.LIMITED) {
            int used = mapper.countTypedSince(userId, startOfToday());
            if (used >= chat().getFreePostsLimited()) {
                throw new BusinessException(ErrorCode.CHAT_FREE_LIMIT,
                        "오늘 직접 쓸 수 있는 글 " + chat().getFreePostsLimited() + "개를 모두 썼어요. 원탭 제보는 계속 올릴 수 있어요.");
            }
        }
        return t;
    }

    /** 도배 제재 — 신뢰도 −5, 글쓰기 30분 제한 */
    @Transactional
    public void penalizeSpam(long userId) {
        ensure(userId);
        mapper.penalize(userId, chat().getSpamPenalty(), chat().getSpamBlockMinutes());
    }

    /**
     * 제보가 맞는 것으로 확인됐을 때 회복 +1 (하루 최대 +5).
     * 검증 수단이 따로 없으므로 **정보성 제보가 👍 {@code helpful-step}(10)개를 넘는 순간**을 확인된 것으로 본다
     * (규칙 문서의 "도움 알림" 과 같은 기준을 쓴다 — 추정).
     */
    @Transactional
    public void recoverVerified(long userId) {
        ensure(userId);
        mapper.recoverVerified(userId, TimeUtil.today(), chat().getRecoverDailyMax());
    }

    /** 주간 요약용 제보 수 카운터 올리기 (글은 24시간 뒤 삭제되므로 세어서 보관한다) */
    @Transactional
    public void countPost(long userId) {
        ensure(userId);
        mapper.bumpWeekPosts(userId, weekStart());
    }

    /** 패널티 없이 7일을 보낸 사람에게 +3 (시작 점수까지만 = 회복) */
    @Transactional
    public int weeklyBonus() {
        return mapper.bonusNoPenalty(daysAgo(chat().getNoPenaltyDays()), chat().getNoPenaltyBonus(), START_SCORE);
    }

    /**
     * 광고 제거 적용 여부 — 최근 7일 👍 30개 이상 또는 한 달 100개 이상.
     * 정보성 제보에 받은 👍 만, 서로 주고받은 것은 빼고 세며, 신뢰도 50 이상인 계정만 대상이다.
     */
    public boolean adFree(ChatTrust t, int likes7d, int likes30d) {
        if (t.getScore() < START_SCORE) return false;
        return likes7d >= chat().getAdFreeWeekLikes() || likes30d >= chat().getAdFreeMonthLikes();
    }

    /** GET /chat/me — 내 참여 상태 (점수는 내려주지 않는다) */
    @Transactional
    public ChatMe me(long userId) {
        ChatTrust t = ensure(userId);
        int likes7d = mapper.countLikesReceived(userId, daysAgo(7));
        int likes30d = mapper.countLikesReceived(userId, daysAgo(30));
        boolean adFree = adFree(t, likes7d, likes30d);
        int need = adFree ? 0 : Math.max(0, chat().getAdFreeWeekLikes() - likes7d);
        Integer freeLeft = null;
        ChatBand band = t.band();
        if (band == ChatBand.CHIP_ONLY) {
            freeLeft = 0;
        } else if (band == ChatBand.LIMITED) {
            freeLeft = Math.max(0, chat().getFreePostsLimited() - mapper.countTypedSince(userId, startOfToday()));
        }
        OffsetDateTime block = t.getWriteBlockUntil();
        if (block != null && !block.isAfter(OffsetDateTime.now())) block = null;
        int weekPosts = weekStart().equals(t.getWeekStart()) ? t.getWeekPosts() : 0;
        int weekHelped = mapper.countLikesReceived(userId, weekStart().atStartOfDay(TimeUtil.SEOUL).toOffsetDateTime());
        return new ChatMe(band, freeLeft, block, adFree, need, likes7d, likes30d, weekPosts, weekHelped);
    }

    /** 최근 n일 동안 정보성 제보로 받은 👍 (서로 주고받은 것 제외) */
    public int likesReceived(long userId, int days) {
        return mapper.countLikesReceived(userId, daysAgo(days));
    }
}
