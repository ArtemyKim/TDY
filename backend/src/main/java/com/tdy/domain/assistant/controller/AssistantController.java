package com.tdy.domain.assistant.controller;

import java.io.IOException;
import java.io.InputStream;

import org.springframework.core.io.ClassPathResource;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * 챗봇(TDY 교통 도우미) API (API.md §12-1). GET /api/assistant/faq → resources/assistant/faq.json 그대로.
 * 서버 시작 때 한 번 읽어 두고 외부 API 는 호출하지 않는다. 기능 안내 문구를 바꿀 때는 faq.json 만 고친다.
 */
@RestController
@RequestMapping("/api/assistant")
public class AssistantController {

    private final JsonNode faq;

    public AssistantController(ObjectMapper objectMapper) throws IOException {
        try (InputStream in = new ClassPathResource("assistant/faq.json").getInputStream()) {
            this.faq = objectMapper.readTree(in);
        }
    }

    /** 기능 안내 목록 { features: [{ id, title, description, status, howTo? }] }. status 는 "현재 상태" 문구(없으면 null), howTo 는 이용 방법 단계 */
    @GetMapping("/faq")
    public JsonNode faq() {
        return faq;
    }
}
