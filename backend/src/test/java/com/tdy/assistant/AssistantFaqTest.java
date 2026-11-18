package com.tdy.assistant;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.tdy.domain.assistant.controller.AssistantController;

/** 챗봇 기능 안내(faq.json) — 기능 5개가 정해진 순서로 있고, 스케줄러만 "현재 상태" 문구를 가진다 */
class AssistantFaqTest {

    @Test
    void 기능_안내_5개와_스케줄러_상태_문구() throws Exception {
        JsonNode features = new AssistantController(new ObjectMapper(), null, null).faq().get("features"); // 기능 안내만 보므로 서비스·AI 는 null

        List<String> ids = new ArrayList<>();
        for (JsonNode f : features) {
            ids.add(f.path("id").asText());
            assertFalse(f.path("title").asText().isBlank());
            assertFalse(f.path("description").asText().isBlank());
            // 프론트는 status 가 null 이면 "현재 상태" 줄을 그리지 않는다
            assertEquals(f.path("id").asText().equals("scheduler"), !f.path("status").isNull());
        }
        assertEquals(List.of("routine", "seat-prediction", "incident", "scheduler", "messenger"), ids);
        assertTrue(features.get(3).path("status").asText().contains("준비 중"));
        // 정류장 메신저는 바로가기 대신 이용 방법(단계 목록)을 보여 준다
        assertTrue(features.get(4).path("howTo").isArray() && features.get(4).path("howTo").size() > 0);
    }
}
