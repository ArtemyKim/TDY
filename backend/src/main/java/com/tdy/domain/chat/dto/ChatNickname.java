package com.tdy.domain.chat.dto;

import java.time.LocalDate;

/** chat_nicknames 한 행: (사용자, 정류장, 날짜)마다 랜덤 닉네임·아바타색 유지 */
public class ChatNickname {
    private Long userId;
    private String stopId;
    private LocalDate date;
    private String nickname;
    private String avatarColor;

    public Long getUserId() { return userId; }
    public void setUserId(Long userId) { this.userId = userId; }
    public String getStopId() { return stopId; }
    public void setStopId(String stopId) { this.stopId = stopId; }
    public LocalDate getDate() { return date; }
    public void setDate(LocalDate date) { this.date = date; }
    public String getNickname() { return nickname; }
    public void setNickname(String nickname) { this.nickname = nickname; }
    public String getAvatarColor() { return avatarColor; }
    public void setAvatarColor(String avatarColor) { this.avatarColor = avatarColor; }
}
