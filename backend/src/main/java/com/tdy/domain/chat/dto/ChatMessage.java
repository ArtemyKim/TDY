package com.tdy.domain.chat.dto;

import java.time.OffsetDateTime;

import com.fasterxml.jackson.annotation.JsonIgnore;

/**
 * chat_messages 한 행 = API 의 ChatMessage (API.md §12).
 * { id, stopId, stopName, nickname, avatarColor, content, createdAt, mine }
 * mine 은 요청한 사용자(JWT)와 userId 가 같을 때 true — 브로드캐스트에서는 항상 false.
 */
public class ChatMessage {
    private Long id;
    private String stopId;
    private String stopName;
    private Long userId;
    private String nickname;
    private String avatarColor;
    private String content;
    private OffsetDateTime createdAt;
    private boolean mine;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public String getStopId() { return stopId; }
    public void setStopId(String stopId) { this.stopId = stopId; }
    public String getStopName() { return stopName; }
    public void setStopName(String stopName) { this.stopName = stopName; }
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
}
