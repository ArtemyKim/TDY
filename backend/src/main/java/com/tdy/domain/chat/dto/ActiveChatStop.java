package com.tdy.domain.chat.dto;

/** GET /chat/stops/active 한 건: { stopId, name, count } — 24시간 내 글이 있는 정류장 (필터 칩) */
public class ActiveChatStop {
    private String stopId;
    private String name;
    private int count;
    public String getStopId() { return stopId; }
    public void setStopId(String stopId) { this.stopId = stopId; }
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public int getCount() { return count; }
    public void setCount(int count) { this.count = count; }
}
