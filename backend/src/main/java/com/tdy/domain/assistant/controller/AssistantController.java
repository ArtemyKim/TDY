package com.tdy.domain.assistant.controller;

import java.io.IOException;
import java.io.InputStream;

import org.springframework.core.io.ClassPathResource;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.tdy.domain.assistant.dto.AssistantArrival;
import com.tdy.domain.assistant.dto.AssistantIntent;
import com.tdy.domain.assistant.service.AssistantLlmClient;
import com.tdy.domain.assistant.service.AssistantService;

/**
 * 챗봇(TDY 교통 도우미) API (API.md §12-1).
 * GET /api/assistant/faq → resources/assistant/faq.json 그대로. 서버 시작 때 한 번 읽어 두고 외부 API 는 호출하지 않는다. 기능 안내 문구를 바꿀 때는 faq.json 만 고친다.
 * GET /api/assistant/arrival?routeId&stopId → 노선 하나·정류장 하나의 도착 카드 (노선 1개만 실시간 활성 등록)
 * GET /api/assistant/understand?text → 문장에서 기능·이름 (로컬 Ollama, 질문당 1회). Ollama 가 꺼져 있거나 실패하면 204 → 챗봇은 키워드 규칙으로
 */
@RestController
@RequestMapping("/api/assistant")
public class AssistantController {

    private final JsonNode faq;
    private final AssistantService assistantService;
    private final AssistantLlmClient llm;

    public AssistantController(ObjectMapper objectMapper, AssistantService assistantService, AssistantLlmClient llm) throws IOException {
        try (InputStream in = new ClassPathResource("assistant/faq.json").getInputStream()) {
            this.faq = objectMapper.readTree(in);
        }
        this.assistantService = assistantService;
        this.llm = llm;
    }

    /** 기능 안내 목록 { features: [{ id, title, description, status, howTo? }] }. status 는 "현재 상태" 문구(없으면 null), howTo 는 이용 방법 단계 */
    @GetMapping("/faq")
    public JsonNode faq() {
        return faq;
    }

    @GetMapping("/arrival")
    public AssistantArrival arrival(@RequestParam String routeId, @RequestParam String stopId) {
        return assistantService.arrival(routeId, stopId);
    }

    @GetMapping("/understand")
    public ResponseEntity<AssistantIntent> understand(@RequestParam String text) {
        return llm.classify(text).map(ResponseEntity::ok).orElse(ResponseEntity.noContent().build());
    }
}
