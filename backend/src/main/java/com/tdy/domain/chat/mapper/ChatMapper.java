package com.tdy.domain.chat.mapper;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import com.tdy.domain.chat.dto.ActiveChatStop;
import com.tdy.domain.chat.dto.ChatMessage;
import com.tdy.domain.chat.dto.ChatNickname;
import com.tdy.domain.chat.dto.ChatTrust;

/** chat_messages / chat_likes / chat_nicknames / chat_trust 매퍼 (XML: mapper/ChatMapper.xml). 익명 메신저 (API.md §12). */
@Mapper
public interface ChatMapper {
    /**
     * since 이후 글, 최신순 limit 건. stopId·stopIds 가 모두 null 이면 전체, stopIds 는 주변 정류장 묶음(전체 탭).
     * viewerId 를 주면 그 사람이 👍 을 누른 글에 liked = true 가 붙는다 (비회원은 null)
     */
    List<ChatMessage> findRecent(@Param("stopId") String stopId, @Param("stopIds") List<String> stopIds,
                                 @Param("since") OffsetDateTime since, @Param("limit") int limit,
                                 @Param("viewerId") Long viewerId);
    /** 👍·도움 알림 처리용 글 한 건 (종류·작성자·시각·집계 포함) */
    ChatMessage findById(@Param("id") long id);
    List<ActiveChatStop> findActiveStops(@Param("since") OffsetDateTime since);
    int insert(ChatMessage m);
    /** 내 글 지우기 — 글쓴이 본인일 때만 지워진다(다른 사람 id 면 0) */
    int deleteMine(@Param("id") long id, @Param("userId") long userId);
    int deleteBefore(@Param("before") OffsetDateTime before);
    /** since 이후 이 사용자가 **직접 쓴** 글 수 (신뢰도 30~49 의 "하루 3개" 검사. 고른 종류와 무관) */
    int countTypedSince(@Param("userId") long userId, @Param("since") OffsetDateTime since);
    /** 👍 수와 "알림 보낸 마지막 10의 배수" 를 갱신 */
    int updateLikes(@Param("id") long id, @Param("likeCount") int likeCount, @Param("notifiedLikes") int notifiedLikes);

    // ===== 👍 도움됐어요 =====
    /** 한 계정이 한 글에 한 번만 — 이미 눌렀으면 0을 돌려준다 */
    int insertLike(@Param("messageId") long messageId, @Param("userId") long userId,
                   @Param("authorId") long authorId, @Param("kind") String kind);
    /** 👍 취소 — 누른 적이 없으면 0 */
    int deleteLike(@Param("messageId") long messageId, @Param("userId") long userId);
    int countLikes(@Param("messageId") long messageId);
    /**
     * since 이후 이 사람이 받은 👍 수 — 광고 제거권·주간 요약 집계.
     * 원탭이든 직접 쓴 글이든 가리지 않는다 (잡담은 👍 를 못 받으므로 저절로 걸러진다).
     * 두 계정이 서로 주고받은 👍 은 빠진다 (반대 방향 👍 이 있으면 그 사람의 👍 은 세지 않는다)
     */
    int countLikesReceived(@Param("authorId") long authorId, @Param("since") OffsetDateTime since);
    int deleteLikesBefore(@Param("before") OffsetDateTime before);
    /** 글을 지울 때 그 글에 달린 👍 도 함께 지운다 (지운 글로 광고 제거권이 계속 쌓이지 않게) */
    int deleteLikesOf(@Param("messageId") long messageId);

    // ===== 신뢰도 =====
    ChatTrust findTrust(@Param("userId") long userId);
    /** 처음 글을 쓰는 사람의 기본 행(시작 50)을 만든다. 이미 있으면 아무것도 하지 않는다 */
    int insertTrustIfAbsent(@Param("userId") long userId, @Param("score") int score);
    /** 도배 제재 — 점수를 깎고 글쓰기를 blockMinutes 분 막는다 */
    int penalize(@Param("userId") long userId, @Param("penalty") int penalty, @Param("blockMinutes") int blockMinutes);
    /** 제보가 검증된 회복 +1 — 하루 dailyMax 건까지만 올라간다 (상한에 걸리면 0) */
    int recoverVerified(@Param("userId") long userId, @Param("today") LocalDate today, @Param("dailyMax") int dailyMax);
    /** 패널티 없이 before 이전부터 지낸 사람에게 보너스 (시작 점수까지만 올린다 = 회복) */
    int bonusNoPenalty(@Param("before") OffsetDateTime before, @Param("bonus") int bonus,
                       @Param("startScore") int startScore);
    /** 주간 요약용 제보 수 카운터 — 주가 바뀌면 1로 초기화하고 올린다 */
    int bumpWeekPosts(@Param("userId") long userId, @Param("weekStart") LocalDate weekStart);
    /** 주간 요약 대상: 이번 주에 제보가 있는 사람 */
    List<ChatTrust> findWeeklyTargets();
    /** 주간 요약을 보낸 뒤 카운터 초기화 */
    int resetWeekPosts(@Param("weekStart") LocalDate weekStart);

    // ===== 닉네임 =====
    ChatNickname findNickname(@Param("userId") long userId, @Param("stopId") String stopId, @Param("date") LocalDate date);
    /** 이미 있으면 무시 (동시 요청 대비) */
    int insertNickname(ChatNickname n);
    int deleteNicknamesBefore(@Param("before") LocalDate before);
}
