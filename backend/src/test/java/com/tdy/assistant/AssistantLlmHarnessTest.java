package com.tdy.assistant;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.web.client.RestClient;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.tdy.domain.assistant.dto.AssistantIntent;
import com.tdy.domain.assistant.service.AssistantLlmClient;

/**
 * 챗봇 AI 하네스 — 질문 목록(test/resources/assistant/llm-cases*.json)을 로컬 Ollama 에 차례로 보내 정답률과 시간을 잰다.
 * 평소 mvn test 에서는 건너뛴다. Ollama 를 켜고 직접 실행할 때만:
 *   mvn test -Dtest=AssistantLlmHarnessTest -Dllm.harness=true [-Dllm.model=qwen3:8b] [-Dllm.cases=llm-cases.json,llm-cases-2.json]
 * llm-cases.json = 처음 30개, llm-cases-2.json = 그때 틀린 5개 + 새 질문 30개, llm-cases-3.json = 2차 규칙 뒤 처음 보는 30개, llm-cases-4.json = 3차 규칙 뒤 처음 보는 30개(일반화 확인용), llm-cases-5.json = 세트4 오답으로 지명 칸 규칙을 더한 뒤 처음 보는 30개
 * 결과는 화면과 backend/target/llm-harness.txt 에 남는다.
 */
@EnabledIfSystemProperty(named = "llm.harness", matches = "true")
class AssistantLlmHarnessTest {

    @Test
    void 질문_목록_정답률과_시간() throws Exception {
        ObjectMapper om = new ObjectMapper();
        String model = System.getProperty("llm.model", "qwen3:4b");
        AssistantLlmClient ai = new AssistantLlmClient(RestClient.builder(), om, "http://localhost:11434", model);
        ai.classify("안녕"); // 첫 질문은 모델 불러오기 시간이 들어가므로 측정에서 뺀다
        StringBuilder out = new StringBuilder("모델 " + model + "\n");
        int allTypeOk = 0;
        for (String file : System.getProperty("llm.cases", "llm-cases.json").split(",")) { // 여러 세트는 쉼표로
            JsonNode cases = om.readTree(getClass().getResourceAsStream("/assistant/" + file.trim()));
            out.append("\n===== 질문 ").append(file.trim()).append("\n");
            int ok = 0, typeOk = 0;
            long totalMs = 0, maxMs = 0;
            for (JsonNode c : cases) {
                long t0 = System.nanoTime();
                AssistantIntent r = ai.classify(c.path("q").asText()).orElse(null);
                long ms = (System.nanoTime() - t0) / 1_000_000;
                totalMs += ms;
                maxMs = Math.max(maxMs, ms);
                boolean typeHit = r != null && r.type().equals(c.path("type").asText());
                boolean hit = typeHit && same(c, "route", r.route()) && same(c, "from", r.from())
                        && same(c, "to", r.to()) && same(c, "place", r.place());
                if (typeHit) typeOk++;
                if (hit) ok++;
                out.append(String.format("%s %5dms  %s%n         정답 %s%n         결과 %s%n",
                        hit ? "O" : "X", ms, c.path("q").asText(), c, r));
            }
            out.append(String.format("%s: 정답 %d/%d (기능만 %d/%d) · 평균 %dms · 최대 %dms%n",
                    file.trim(), ok, cases.size(), typeOk, cases.size(), totalMs / cases.size(), maxMs));
            allTypeOk += typeOk;
        }

        System.out.print(out);
        Files.writeString(Path.of("target", "llm-harness.txt"), out);
        assertTrue(allTypeOk > 0, "AI 답이 하나도 맞지 않음 — Ollama 가 켜져 있고 모델(" + model + ")이 받아져 있는지 확인");
    }

    /** 정답에 적힌 칸만 채점. 빈 문자열이면 비어 있어야 정답, 값이면 띄어쓰기와 끝의 역·정류장을 빼고 같아야 정답 (예: 신도림 = 신도림역) */
    private static boolean same(JsonNode c, String key, String actual) {
        if (!c.has(key)) return true;
        return norm(c.path(key).asText()).equals(norm(actual == null ? "" : actual));
    }

    private static String norm(String s) {
        return s.replace(" ", "").replaceAll("(역|정류장)$", "");
    }
}
