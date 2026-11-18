package com.tdy.domain.chat.dto;

import java.time.OffsetDateTime;

import com.fasterxml.jackson.annotation.JsonIgnore;

/**
 * chat_messages 한 행 = API 의 ChatMessage (API.md §12).
 * { id, stopId, stopName, stopNumber, nickname, avatarColor, content, createdAt, mine,
 *   kind, validMin, likeCount, liked, verified, folded }
 * mine 은 요청한 사용자(JWT)와 userId 가 같을 때 true — 브로드캐스트에서는 항상 false.
 * kind·validMin 으로 화면이 유효시간이 지난 제보를 흐리게 바꾸고 👍 을 막는다.
 * verified·folded 는 작성자 신뢰도 구간에서 나오는 표시 방식 (점수 자체는 내려주지 않는다).
 */
public class ChatMessage {
    private Long id;
    private String stopId;
    private String stopName;
    /** 정류장 번호(정류장 기둥에 적힌 번호) — 같은 이름 정류장이 여러 개일 때 구분용 */
    private String stopNumber;
    private Long userId;
    private String nickname;
    private String avatarColor;
    private String content;
    private OffsetDateTime createdAt;
    private boolean mine;
    /** 글 종류 (PASS·SEAT·CROWD·FREE) — 서버가 글 내용을 원탭 문구와 맞춰 정한다 */
    private String kind;
    /** 👍 수 */
    private int likeCount;
    /** 요청한 사람이 이 글에 👍 을 눌렀나 (비회원·브로드캐스트는 false) */
    private boolean liked;
    /** 작성자 신뢰도 (화면에는 내려주지 않고 verified·folded 를 만드는 데만 쓴다) */
    private int authorScore = 50;
    /** "n명에게 도움이 됐어요" 알림을 이미 보낸 마지막 10의 배수 (서버 내부용) */
    private int notifiedLikes;
    /** 직접 쓴 글인가 (원탭 문구와 글자가 다른 글) — 자유글 제한을 거는 기준. 화면에는 내려주지 않는다 */
    private boolean typed;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public String getStopId() { return stopId; }
    public void setStopId(String stopId) { this.stopId = stopId; }
    public String getStopName() { return stopName; }
    public void setStopName(String stopName) { this.stopName = stopName; }
    public String getStopNumber() { return stopNumber; }
    public void setStopNumber(String stopNumber) { this.stopNumber = stopNumber; }
    @JsonIgnore
    public Long getUserId() { return userId; }
    public void setUserId(Long userId) { this.userId = userId; }
    public String getNickname() { return nickname; }
    public void setNickname(String nickname) { this.nickname = nickname; }
    public String getAvatarColor() { return avatarColor; }
    public void setAvatarColor(String avatarColor) { this.avatarColor = avatarColor; }
    public String getContent() { return content; }
    public void setContent(String content) { this.content = content; }
    public OffsetDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(OffsetDateTime createdAt) { this.createdAt = createdAt; }
    public boolean isMine() { return mine; }
    public void setMine(boolean mine) { this.mine = mine; }
    public String getKind() { return kind; }
    public void setKind(String kind) { this.kind = kind; }
    public int getLikeCount() { return likeCount; }
    public void setLikeCount(int likeCount) { this.likeCount = likeCount; }
    public boolean isLiked() { return liked; }
    public void setLiked(boolean liked) { this.liked = liked; }
    @JsonIgnore
    public int getAuthorScore() { return authorScore; }
    public void setAuthorScore(int authorScore) { this.authorScore = authorScore; }
    @JsonIgnore
    public int getNotifiedLikes() { return notifiedLikes; }
    public void setNotifiedLikes(int notifiedLikes) { this.notifiedLikes = notifiedLikes; }
    @JsonIgnore
    public boolean isTyped() { return typed; }
    public void setTyped(boolean typed) { this.typed = typed; }

    /** 이 종류의 유효시간(분). 지나면 화면이 흐리게 바꾸고 "지난 정보" 를 붙인다 */
    public int getValidMin() {
        return ChatKind.of(kind).getValidMin();
    }

    /** 작성자 신뢰도 80~100 → 닉네임 옆 ✓ */
    public boolean isVerified() {
        return ChatBand.of(authorScore) == ChatBand.VERIFIED;
    }

    /** 작성자 신뢰도 30~49 → 글을 접어서 표시(눌러야 펼쳐짐) */
    public boolean isFolded() {
        return ChatBand.of(authorScore) == ChatBand.LIMITED;
    }
}
