package com.tdy.domain.assistant.dto;

/**
 * 챗봇 AI(4단계)가 문장에서 뽑은 기능과 이름.
 * type: route(경로 찾기) | bus(버스·정류장 조회) | incident(이례상황) | briefing(루틴 브리핑) | guide(기능 안내) | unknown(모름)
 * 기능마다 쓰는 칸만 채우고 나머지는 null — route: from·to / bus: route·place / incident: place
 */
public record AssistantIntent(String type, String route, String from, String to, String place) {
}
