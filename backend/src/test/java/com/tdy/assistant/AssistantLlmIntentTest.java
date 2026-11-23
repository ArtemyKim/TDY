package com.tdy.assistant;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import org.junit.jupiter.api.Test;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.tdy.domain.assistant.dto.AssistantIntent;
import com.tdy.domain.assistant.service.AssistantLlmClient;

/** 챗봇 AI 답 정리 — 기능별로 쓰는 칸만 남기고, 버스 번호는 문장에서 찾는다 (Ollama 없이 도는 테스트, 실제로 받았던 답으로 확인) */
class AssistantLlmIntentTest {

    private final ObjectMapper om = new ObjectMapper();

    @Test
    void 경로찾기는_출발_도착만_남긴다() throws Exception {
        // qwen3:4b 가 실제로 준 답: 노선·장소 칸에 엉뚱한 값
        AssistantIntent r = AssistantLlmClient.toIntent(om.readTree(
                "{\"기능\":\"경로찾기\",\"노선\":\"구로구청\",\"출발\":\"구로구청\",\"도착\":\"에버랜드\",\"장소\":\"구로구청\"}"),
                "나 구로구청에서 에버랜드 갈건데 어떻게 가?");
        assertEquals(new AssistantIntent("route", null, "구로구청", "에버랜드", null), r);
    }

    @Test
    void 버스조회는_번호를_문장에서_찾는다() throws Exception {
        // qwen3:8b 가 실제로 준 답: 노선 칸에 기능 이름("버스조회")
        AssistantIntent r = AssistantLlmClient.toIntent(om.readTree(
                "{\"기능\":\"버스조회\",\"노선\":\"버스조회\",\"출발\":\"\",\"도착\":\"\",\"장소\":\"고촌\"}"),
                "1004번 고촌에 언제 와?");
        assertEquals(new AssistantIntent("bus", "1004", null, null, "고촌"), r);
        assertEquals("M6117", bus("m6117 좌석 남았어?"));
        assertEquals("9401", bus("10시에 9401 와?")); // 10시는 시각이라 번호가 아니다
        assertNull(bus("20분 뒤에 오는 버스"));
    }

    private String bus(String text) throws Exception {
        return AssistantLlmClient.toIntent(om.readTree("{\"기능\":\"버스조회\"}"), text).route();
    }

    @Test
    void 지명_값_정리() throws Exception {
        // 모두 qwen3:4b 가 하네스에서 실제로 준 답
        assertEquals(new AssistantIntent("route", null, null, "김포공항", null), // '에서' 없이 나온 곳은 도착
                intent("김포공항 가려면 뭐 타?", "경로찾기", "출발", "김포공항"));
        assertEquals(new AssistantIntent("route", null, "신도림", "강남역", null), // "지금 ○○이야" = 출발
                intent("강남역까지 어떻게 가야 돼? 지금 신도림이야", "경로찾기", "도착", "강남역"));
        assertEquals("사당역", intent("사당역 정류장에 버스 언제 와?", "버스조회", "장소", "사당역 정류장").place());
        assertEquals("고촌", intent("고촌 정류장 버스 도착 정보", "버스조회", "장소", "버스 도착 정보").place());
        assertEquals("서울역", intent("서울역 근처 사고 있어?", "이례상황", "장소", "서울역 근처").place());
        assertNull(intent("오늘 집회 하는 곳 알려줘", "이례상황", "장소", "오늘").place());
        assertEquals(new AssistantIntent("route", null, "신도림", "강남역", null), // '까지'가 붙은 곳이 출발 칸에 → 자리 바꿈
                intent("강남역까지 어떻게 가야 돼? 지금 신도림이야", "경로찾기", "출발", "강남역", "도착", "신도림"));
        assertEquals(new AssistantIntent("route", null, null, "잠실", null), // 한 글자 "로"는 버림, '로 가는'이 붙은 곳은 도착
                intent("잠실로 가는 제일 빠른 방법", "경로찾기", "출발", "잠실", "도착", "로"));
    }

    @Test
    void 갈_곳_없는_경로는_브리핑이나_모름() throws Exception {
        // 예시 지명("사당에서 수원")을 베낀 답 → 문장에 없는 지명은 버려져 갈 곳이 없다
        assertEquals("unknown", intent("오늘 미세먼지 어때?", "경로찾기", "출발", "사당", "도착", "수원").type());
        assertEquals("briefing", intent("출근 버스 지금 출발하면 돼?", "경로찾기", "출발", "지금", "도착", "출근").type());
        assertEquals("briefing", intent("출근 버스 지금 출발하면 돼?", "경로찾기", "도착", "출발하면 돼").type());
        assertEquals("route", intent("퇴근길에 강남역 가려면?", "경로찾기", "도착", "강남역").type()); // 목적지가 있으면 경로
    }

    @Test
    void 문장으로_기능과_출발을_한번_더_본다() throws Exception {
        // 하네스 세 번째 세트(처음 보는 질문)에서 틀린 유형
        assertEquals(new AssistantIntent("route", null, "일산", "판교", null), // '에서'가 있으면 출근 이야기라도 경로
                intent("일산에서 판교 출근하려면 뭐 타야 돼?", "경로찾기", "출발", "일산", "도착", "판교"));
        assertEquals(new AssistantIntent("route", null, "성수", "건대입구", null), // "○○에서" = 출발
                intent("성수에서 건대입구 가려면", "경로찾기", "도착", "건대입구"));
        assertEquals(new AssistantIntent("bus", "3100", null, null, null), intent("3100번 막차 끊겼어?", "이례상황")); // 번호가 있으면 버스
        assertEquals("bus", intent("마을버스 언제 와?", "경로찾기", "도착", "마을버스").type());
        assertEquals("을지로", intent("을지로 시위 언제 끝나?", "이례상황").place()); // 이례상황 앞의 지명
        assertEquals("신촌", intent("신촌 공사 구간 있어?", "이례상황", "장소", "신촌 공사 구간").place());
        assertNull(intent("오늘 교통 통제 있는 곳 있어?", "이례상황").place());
        assertEquals("briefing", intent("퇴근 버스 상황 어때?", "버스조회", "장소", "상황 어때?").type());
    }

    @Test
    void 지명_칸의_문장_조각을_거른다() throws Exception {
        // 하네스 네 번째 세트(처음 보는 질문)에서 틀린 유형
        assertEquals(new AssistantIntent("route", null, "시청", "이태원", null), // 출발 칸에 문장 조각 → 버리고 "지금 ○○인데"로 출발
                intent("지금 시청인데 이태원 가고 싶어", "경로찾기", "출발", "시청인데 이태원 가고 싶어", "도착", "이태원"));
        assertEquals(new AssistantIntent("bus", "5000", null, null, "강남역"), // "정류장"·번호 낱말은 지명이 아니다
                intent("강남역 정류장 5000번 언제 와", "버스조회", "장소", "정류장 5000번"));
        assertEquals(new AssistantIntent("incident", null, null, null, null), // 갈 곳 없는 경로 + 이례상황 낱말 = 이례상황
                intent("오늘 행진 경로 알려줘", "경로찾기", "도착", "경로 알려줘"));
        assertEquals("대야", intent("대야 가는 버스", "경로찾기", "도착", "대야").to()); // 끝말 '야'는 지명일 수 있다
    }

    @Test
    void 목적지_없는_경로와_출퇴근_모름을_다시_본다() throws Exception {
        // 하네스 다섯 번째 세트(처음 보는 질문)에서 틀린 유형
        assertEquals(new AssistantIntent("bus", null, null, null, "풍무"), // 정류장 + 목적지 표현 없음 = 버스조회
                intent("풍무 정류장에 버스 언제 와요?", "경로찾기", "도착", "풍무"));
        assertEquals(new AssistantIntent("incident", null, null, null, "광화문"), // 이례상황 낱말 + 목적지 표현 없음 = 이례상황
                intent("광화문 행진 경로 알려줘", "경로찾기", "도착", "광화문"));
        assertEquals("route", intent("사고 났다는데 강남 가는 길", "경로찾기", "도착", "강남").type()); // 목적지가 있으면 경로
        assertEquals("briefing", intent("퇴근할 때 몇 시에 나가면 돼?", "모름").type());
        assertNull(intent("지금 도로 공사하는 곳 알려줘", "이례상황", "장소", "도로").place());
    }

    @Test
    void 버스_질문에서_지금_있는_정류장을_살린다() throws Exception {
        // 11-20 사용자 시험: 장소가 비면 노선만 찾아 고르기 단계가 두 번 생겼음
        String q = "나 지금 조리미입구인데 1004번 언제와?";
        AssistantIntent want = new AssistantIntent("bus", "1004", null, null, "조리미입구");
        assertEquals(want, intent(q, "버스조회", "노선", "1004", "장소", "조리미입구인데")); // 끝말 '인데'만 뗀다
        assertEquals(want, intent(q, "버스조회", "노선", "1004", "장소", "조리미입구 정류장")); // 문장에 없는 꼬리말 '정류장'
        assertEquals(want, intent(q, "버스조회", "노선", "1004")); // 장소가 비면 "지금 ○○인데"
        assertEquals(want, intent(q, "모름")); // AI 가 모름이어도 번호 + 지금 있는 곳
        assertEquals(want, intent(q, "경로찾기", "출발", "조리미입구")); // 지금 있는 곳을 갈 곳으로 잘못 봐도
        assertEquals(want, intent(q, "경로찾기", "노선", "1004", "출발", "조리미입구"));
        assertEquals("신도림", intent("지금 신도림이야 강남 가려면?", "경로찾기", "출발", "신도림이야", "도착", "강남").from());

        // 11-22 사용자 시험: "○○에서 + 버스 번호"가 경로 카드로 감
        String q2 = "구로구청에서 구로11 언제와?";
        AssistantIntent want2 = new AssistantIntent("bus", "11", null, null, "구로구청"); // 구로11 전체 번호는 화면(fullRouteNo)이 채운다
        assertEquals(want2, intent(q2, "경로찾기", "출발", "구로구청")); // 출발 + 번호뿐이면 그 정류장의 버스
        assertEquals(want2, intent(q2, "경로찾기", "출발", "구로구청", "도착", "구로11")); // 도착 칸의 버스 번호는 지명이 아니다
        assertEquals(want2, intent(q2, "버스조회", "노선", "11")); // 장소가 비면 "○○에서"
        assertEquals(new AssistantIntent("route", null, "구로구청", "에버랜드", null), intent("구로구청에서 에버랜드 가는 1004번", "경로찾기", "출발", "구로구청", "도착", "에버랜드")); // 갈 곳이 있으면 그대로 경로
    }

    @Test
    void 이례상황_낱말이_없으면_이례상황이_아니다() throws Exception {
        // 11-23 사용자 시험: 모르는 질문이 이례상황으로 감
        assertEquals("unknown", intent("근데 조리미입구가 방향이 두 개인데 어느 정류장인줄 알고 바로 알려줘?", "이례상황", "장소", "조리미입구").type());
        assertEquals("bus", intent("연세대학교 앞에 서대문03 언제와?", "이례상황", "장소", "서대문03").type()); // 번호가 있으면 버스조회 (탈 정류장은 1번 작업에서)
        assertEquals(new AssistantIntent("incident", null, null, null, "종로"), intent("종로 시위 있어?", "이례상황", "장소", "종로")); // 낱말이 있으면 그대로
        assertEquals("incident", intent("이례상황 있어?", "이례상황").type());
    }

    /** 모델 답을 {"기능":…, 칸:값…} 으로 만들어 정리 */
    private AssistantIntent intent(String text, String type, String... kv) throws Exception {
        StringBuilder json = new StringBuilder("{\"기능\":\"" + type + "\"");
        for (int i = 0; i < kv.length; i += 2) json.append(",\"").append(kv[i]).append("\":\"").append(kv[i + 1]).append("\"");
        return AssistantLlmClient.toIntent(om.readTree(json.append("}").toString()), text);
    }

    @Test
    void 모르는_기능_이름은_모름() throws Exception {
        assertEquals("unknown", AssistantLlmClient.toIntent(om.readTree("{\"기능\":\"날씨\"}"), "오늘 날씨 어때?").type());
        assertEquals("briefing", AssistantLlmClient.toIntent(om.readTree("{\"기능\":\"루틴브리핑\",\"노선\":\"출근길\"}"), "오늘 출근길 괜찮아?").type());
    }
}
