package com.tdy.domain.assistant.service;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.tdy.domain.assistant.dto.AssistantIntent;

/**
 * 챗봇 AI (4단계) — 키워드 규칙이 못 알아들은 문장을 로컬 Ollama 모델에 보내 기능과 이름(노선·출발·도착·장소)만 뽑는다.
 * - 질문은 PC 밖으로 나가지 않는다 (Ollama 는 백엔드와 같은 PC/서버에서 실행). 외부 API·키 없음
 * - 답은 JSON 스키마로 강제하고, 생각 모드를 끄고, 길이를 제한한다 (CPU 에서 질문당 약 5초)
 * - 예시는 실제 대화(질문 → JSON 답)로 보여 준다. 버스 번호는 AI 대신 문장에서 규칙으로 찾는다 (작은 모델이 값을 자주 틀려서)
 * - 지명 값은 코드로 한 번 더 거른다: 문장에 없는 말(예시 베끼기)·군더더기(근처, 정류장)·시간·기능 이름·번호·동사 꼴(~인데, ~줘)을 버리고,
 *   '까지·로·가는'이 붙은 곳과 '에서' 없이 나온 곳은 도착, "○○에서"·"지금 ○○이야"의 ○○은 출발로 본다
 * - 기능도 문장으로 한 번 더 본다: 버스 번호가 있으면 버스조회, 목적지 없는 출퇴근 이야기는 루틴 브리핑
 *   (하네스 결과로 정한 규칙, AssistantLlmIntentTest)
 * - Ollama 가 꺼져 있거나 실패하면 빈 값 → 챗봇은 지금처럼 "이해하지 못했어요"
 * - 설정(선택, 개인 application-local.yml): tdy.assistant.llm.url (기본 http://localhost:11434), tdy.assistant.llm.model (기본 qwen3:4b)
 */
@Component
public class AssistantLlmClient {

    private static final Logger log = LoggerFactory.getLogger(AssistantLlmClient.class);

    /** 모델에 주는 설명 */
    static final String SYSTEM = """
            사용자 문장을 기능(경로찾기, 버스조회, 이례상황, 루틴브리핑, 기능안내, 모름) 중 하나로 고르고 값을 채워.
            노선은 버스 번호만, 출발·도착·장소는 문장에 나온 지명만 그대로 적어. 문장에 없는 말은 쓰지 말고, 없으면 빈 문자열.
            탈때야 앱 기능과 관계없는 질문(날씨, 음식, 잡담 등)은 모름.""";

    /** 예시 대화 (질문, 답). 하네스 질문(test/resources/assistant/llm-cases.json)과 겹치지 않게 둔다 */
    static final List<String[]> EXAMPLES = List.of(
            new String[] {"사당에서 수원 가려면?", "{\"기능\":\"경로찾기\",\"노선\":\"\",\"출발\":\"사당\",\"도착\":\"수원\",\"장소\":\"\"}"},
            new String[] {"인천공항 가는 방법", "{\"기능\":\"경로찾기\",\"노선\":\"\",\"출발\":\"\",\"도착\":\"인천공항\",\"장소\":\"\"}"},
            new String[] {"7001 언제 도착해?", "{\"기능\":\"버스조회\",\"노선\":\"7001\",\"출발\":\"\",\"도착\":\"\",\"장소\":\"\"}"},
            new String[] {"G7426 자리 있어?", "{\"기능\":\"버스조회\",\"노선\":\"G7426\",\"출발\":\"\",\"도착\":\"\",\"장소\":\"\"}"},
            new String[] {"종로 시위 있어?", "{\"기능\":\"이례상황\",\"노선\":\"\",\"출발\":\"\",\"도착\":\"\",\"장소\":\"종로\"}"},
            new String[] {"오늘 공사하는 데 있어?", "{\"기능\":\"이례상황\",\"노선\":\"\",\"출발\":\"\",\"도착\":\"\",\"장소\":\"\"}"},
            new String[] {"아침 버스 브리핑해줘", "{\"기능\":\"루틴브리핑\",\"노선\":\"\",\"출발\":\"\",\"도착\":\"\",\"장소\":\"\"}"},
            new String[] {"즐겨찾기 추가하는 법 알려줘", "{\"기능\":\"기능안내\",\"노선\":\"\",\"출발\":\"\",\"도착\":\"\",\"장소\":\"\"}"},
            new String[] {"노래 추천해줘", "{\"기능\":\"모름\",\"노선\":\"\",\"출발\":\"\",\"도착\":\"\",\"장소\":\"\"}"});

    /** 버스 번호: 알파벳 0~1자 + 숫자 2~5자(+ -숫자). 바로 뒤가 시·분·명 같은 단위면 번호가 아니다 (예: 10시) */
    private static final Pattern ROUTE_NO = Pattern.compile(
            "(?<![A-Za-z0-9])([A-Za-z]?\\d{2,5}(?:-\\d{1,2})?)(?![0-9])(?!\\s*(?:시|분|초|명|일|개|월|년|원|석|층|호))");

    /** 모델이 고르는 기능 이름 → 챗봇 기능 코드 */
    private static final Map<String, String> TYPES = Map.of(
            "경로찾기", "route", "버스조회", "bus", "이례상황", "incident",
            "루틴브리핑", "briefing", "기능안내", "guide", "모름", "unknown");

    /** 답 모양 강제 (Ollama format = JSON 스키마) */
    private static final Map<String, Object> FORMAT = Map.of(
            "type", "object",
            "properties", Map.of(
                    "기능", Map.of("type", "string", "enum", List.of("경로찾기", "버스조회", "이례상황", "루틴브리핑", "기능안내", "모름")),
                    "노선", Map.of("type", "string"),
                    "출발", Map.of("type", "string"),
                    "도착", Map.of("type", "string"),
                    "장소", Map.of("type", "string")),
            "required", List.of("기능", "노선", "출발", "도착", "장소"));

    /** 지명 끝에 붙는 군더더기 */
    private static final Pattern PLACE_TAIL = Pattern.compile("\\s*(근처|부근|주변|쪽|앞|정류장|정류소)$");
    /** 지명이 아닌 말 (시간·탈것·기능 이름). 지명 값에서 이런 낱말은 뺀다 */
    private static final Set<String> NOT_PLACE = Set.of("오늘", "지금", "내일", "어제", "이번", "주말", "버스", "지하철", "마을버스",
            "광역버스", "심야버스", "막차", "첫차", "도착", "출발", "시간", "정보", "위치", "상황", "교통", "구간", "곳", "데", "어디", "여기",
            "거기", "출근", "퇴근", "이례상황", "정류장", "정류소", "경로", "방법", "길", "도로",
            "가고", "가는", "가면", "갈", "와", "언제", "어떻게");
    /** 지명이 아닌 낱말 꼴: 버스 번호("5000번"), 동사·문장 끝("시청인데", "싶어", "알려줘", "돼", "신도림이야").
     *  끝말 '야'만은 넣지 않는다 (가야, 대야 같은 지명) */
    private static final Pattern NOT_PLACE_FORM = Pattern.compile(
            "^[A-Za-z]?\\d{2,5}(?:-\\d{1,2})?번?$|(?:싶어|싶은데|줘|주세요|돼|돼요|려면|있어)$");
    /** 지명 뒤에 붙는 서술 끝말 — 낱말을 버리지 않고 끝말만 뗀다 ("조리미입구인데" → "조리미입구", "신도림이야" → "신도림") */
    private static final Pattern COPULA_END = Pattern.compile("(?:인데|이야|이에요|예요)$");
    /** 이례상황 낱말 — 이 말이 든 낱말은 지명이 아니다 ("교통사고", "시위") */
    private static final Pattern INCIDENT_WORD = Pattern.compile("시위|집회|행진|사고|공사|통제");
    /** 이례상황 자체를 묻는 말 ("이례상황 있어?", "돌발 상황") — 지명 거르기에는 쓰지 않는다 */
    private static final Pattern INCIDENT_TOPIC = Pattern.compile("이례|돌발");
    /** "을지로 시위", "광화문 쪽 행진" → 이례상황 앞의 지명 */
    private static final Pattern INCIDENT_PLACE = Pattern.compile("([가-힣A-Za-z0-9]+?)\\s*(?:쪽|근처|앞|주변)?\\s*(?:시위|집회|행진|사고|공사|통제)");
    /** "성수에서" → 출발 */
    private static final Pattern FROM_MARK = Pattern.compile("([가-힣A-Za-z0-9]+?)에서");
    /** "지금 신도림이야", "지금 일산인데" → 지금 있는 곳 = 출발 */
    private static final Pattern NOW_AT = Pattern.compile("지금\\s*([가-힣A-Za-z0-9]+?)(?:이야|야|인데|에 있|이에요|예요)");
    /** "고촌 정류장" → 정류장 이름 */
    private static final Pattern STOP_NAME = Pattern.compile("([가-힣A-Za-z0-9]+?)\\s*(?:정류장|정류소)");
    /** 출퇴근·루틴 이야기 — 출발('에서')·목적지 표현이 없으면 경로가 아니라 루틴 브리핑으로 */
    private static final Pattern COMMUTE = Pattern.compile("출근|퇴근|루틴");
    /** 목적지를 나타내는 말 ("강남역까지", "잠실로 가는", "김포공항 가려면") */
    private static final String DEST_MARK = "\\s*(?:까지|으로|로|에 가|가려면|가는|갈)";
    private static final Pattern ANY_DEST = Pattern.compile("[가-힣A-Za-z0-9]" + DEST_MARK);

    private final RestClient rest;
    private final ObjectMapper om;
    private final String model;

    public AssistantLlmClient(RestClient.Builder builder, ObjectMapper om,
                              @Value("${tdy.assistant.llm.url:http://localhost:11434}") String url,
                              @Value("${tdy.assistant.llm.model:qwen3:4b}") String model) {
        // 공용 externalRestClient(읽기 5초)는 첫 질문(모델 불러오기 포함 약 10초)에 짧아서 따로 만든다
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(1)); // Ollama 가 꺼져 있으면 바로 포기
        factory.setReadTimeout(Duration.ofSeconds(20));
        this.rest = builder.baseUrl(url).requestFactory(factory).build();
        this.om = om;
        this.model = model;
    }

    /** 문장 → 기능·이름. Ollama 가 없거나 실패하면 empty */
    public Optional<AssistantIntent> classify(String text) {
        Map<String, Object> body = Map.of(
                "model", model,
                "stream", false,
                "think", false,
                "keep_alive", "30m", // 모델을 메모리에 올려 둬 다음 질문의 불러오기 시간(약 2초)을 없앤다
                "options", Map.of("temperature", 0, "num_predict", 120), // 80 이면 긴 값에서 JSON 이 잘리는 일이 있었다
                "format", FORMAT,
                "messages", messages(text));
        try {
            String res = rest.post().uri("/api/chat").contentType(MediaType.APPLICATION_JSON).body(body).retrieve().body(String.class);
            return Optional.of(toIntent(om.readTree(om.readTree(res).path("message").path("content").asText()), text));
        } catch (Exception e) {
            log.warn("챗봇 AI 호출 실패: {}", e.toString());
            return Optional.empty();
        }
    }

    /** 설명 → 예시 대화 → 실제 질문. 앞부분이 매번 같아서 Ollama 가 계산을 재사용한다 (두 번째 질문부터 빠름) */
    private static List<Map<String, String>> messages(String text) {
        List<Map<String, String>> list = new ArrayList<>();
        list.add(Map.of("role", "system", "content", SYSTEM));
        for (String[] e : EXAMPLES) {
            list.add(Map.of("role", "user", "content", e[0]));
            list.add(Map.of("role", "assistant", "content", e[1]));
        }
        list.add(Map.of("role", "user", "content", text));
        return list;
    }

    /** 모델 답(JSON) → 기능별로 쓰는 칸만 남긴다. 작은 모델은 빈칸에 엉뚱한 값을 넣기도 해서 나머지는 버린다.
     *  버스 번호는 모델 답 대신 원래 문장에서 찾는다 */
    public static AssistantIntent toIntent(JsonNode c, String text) {
        String type = TYPES.getOrDefault(c.path("기능").asText(), "unknown");
        String routeNo = routeNo(text);
        boolean commute = COMMUTE.matcher(text).find() && !text.contains("에서") && !ANY_DEST.matcher(text).find();
        return switch (type) {
            case "route" -> {
                if (commute) yield briefing(); // "출근 버스 지금 출발하면 돼?"
                String from = place(value(c, "출발"), text);
                String to = place(value(c, "도착"), text);
                if (routeNo != null && to != null && to.toUpperCase().contains(routeNo)) to = null; // 도착 칸에 버스 번호("구로11")가 든 답
                if (from != null && isDest(from, text) && (to == null || !isDest(to, text))) { // "강남역까지 …" 가 출발 칸에 들어간 경우
                    String t = to;
                    to = from;
                    from = t;
                } else if (to == null && from != null && !text.contains(from + "에서")) { // '에서' 없이 나온 곳 하나뿐이면 도착
                    to = from;
                    from = null;
                }
                if (from != null && to != null && from.contains(to)) from = null; // 출발 칸에 도착까지 든 문장 조각 ("시청인데 이태원 가고 싶어")
                if (from == null) from = place(find(NOW_AT, text), text);
                if (from == null) from = place(find(FROM_MARK, text), text);
                if (from != null && from.equals(to)) from = null;
                if (routeNo != null && from != null && to == null) yield bus(routeNo, from); // "구로구청에서 구로11 언제와?" — 출발 + 버스 번호뿐 = 그 정류장의 버스
                if (routeNo != null && from == null && to != null && !isDest(to, text) && to.equals(place(find(NOW_AT, text), text)))
                    yield bus(routeNo, to); // "지금 조리미입구인데 1004번 언제와?" — 갈 곳이 아니라 지금 있는 곳 + 버스 번호 = 그 정류장의 버스
                if (from == null && to != null && !isDest(to, text)) { // 출발도 목적지 표현도 없는 경로 답
                    if (STOP_NAME.matcher(text).find()) yield bus(routeNo, place(find(STOP_NAME, text), text)); // "풍무 정류장에 버스 언제 와요?"
                    if (INCIDENT_WORD.matcher(text).find()) // "광화문 행진 경로 알려줘"
                        yield new AssistantIntent("incident", null, null, null, place(find(INCIDENT_PLACE, text), text));
                }
                if (from == null && to == null) // 갈 곳이 없으면 경로 질문이 아니다 (예: 미세먼지 질문에 예시 지명을 베낀 답)
                    yield routeNo != null || text.contains("버스") ? bus(routeNo, null)
                            : INCIDENT_WORD.matcher(text).find() // "오늘 행진 경로 알려줘"
                                    ? new AssistantIntent("incident", null, null, null, place(find(INCIDENT_PLACE, text), text))
                            : COMMUTE.matcher(text).find() ? briefing() : new AssistantIntent("unknown", null, null, null, null);
                yield new AssistantIntent(type, null, from, to, null);
            }
            case "bus" -> {
                if (commute && routeNo == null) yield briefing(); // "퇴근 버스 상황 어때?"
                yield bus(routeNo, busPlace(c, text));
            }
            case "incident" -> {
                if (!INCIDENT_WORD.matcher(text).find() && !INCIDENT_TOPIC.matcher(text).find()) // 이례상황 낱말이 없으면 이례상황이 아니다 ("근데 조리미입구가 방향이 두 개인데 …")
                    yield routeNo != null ? bus(routeNo, busPlace(c, text)) : commute ? briefing() : new AssistantIntent("unknown", null, null, null, null);
                String place = place(value(c, "장소"), text);
                if (place == null) place = place(find(INCIDENT_PLACE, text), text);
                yield place == null && routeNo != null ? bus(routeNo, null) // "3100번 막차 끊겼어?"
                        : new AssistantIntent(type, null, null, null, place);
            }
            case "unknown" -> routeNo != null ? bus(routeNo, busPlace(c, text)) // 모름이어도 번호가 있으면 버스조회 + 탈 정류장
                    : commute ? briefing() // "퇴근할 때 몇 시에 나가면 돼?"
                    : new AssistantIntent(type, null, null, null, null);
            default -> new AssistantIntent(type, null, null, null, null);
        };
    }

    private static AssistantIntent bus(String routeNo, String place) {
        return new AssistantIntent("bus", routeNo, null, null, place);
    }

    private static AssistantIntent briefing() {
        return new AssistantIntent("briefing", null, null, null, null);
    }

    /** 지명 값 정리: 문장에 없으면 버리고(예시 베끼기·지어내기), 끝의 근처·정류장 등을 떼고, 시간·기능 이름 낱말은 뺀다 */
    static String place(String v, String text) {
        if (v == null) return null;
        String prev;
        do { // 꼬리말(정류장·앞·근처)을 먼저 떼고 문장에 있는지 본다 — 문장엔 없는 "정류장"을 AI 가 붙여도 살리려고
            prev = v;
            v = PLACE_TAIL.matcher(v).replaceAll("");
        } while (!v.equals(prev));
        if (!text.replace(" ", "").contains(v.replace(" ", ""))) return null;
        v = String.join(" ", Arrays.stream(v.split("\\s+"))
                .map(w -> COPULA_END.matcher(w).replaceAll(""))
                .filter(w -> !w.isEmpty() && !NOT_PLACE.contains(w) && !INCIDENT_WORD.matcher(w).find()
                        && !NOT_PLACE_FORM.matcher(w).find()).toList());
        return v.length() < 2 ? null : v; // 한 글자는 조사("로")로 본다
    }

    /** 버스 질문의 탈 정류장: AI 장소 → "고촌 정류장" → "지금 조리미입구인데" (지금 있는 곳) → "구로구청에서" */
    private static String busPlace(JsonNode c, String text) {
        String place = place(value(c, "장소"), text);
        if (place == null) place = place(find(STOP_NAME, text), text);
        if (place == null) place = place(find(NOW_AT, text), text);
        if (place == null) place = place(find(FROM_MARK, text), text); // "구로구청에서 구로11 언제와?"
        return place;
    }

    /** 문장에서 이 지명 바로 뒤에 목적지 표현이 붙어 있나 */
    private static boolean isDest(String place, String text) {
        return Pattern.compile(Pattern.quote(place) + DEST_MARK).matcher(text).find();
    }

    private static String find(Pattern p, String text) {
        Matcher m = p.matcher(text);
        return m.find() ? m.group(1) : null;
    }

    /** 문장에서 버스 번호 (없으면 null). 예: "1004번 고촌에 언제 와?" → 1004, "m6117 좌석" → M6117 */
    static String routeNo(String text) {
        Matcher m = ROUTE_NO.matcher(text);
        return m.find() ? m.group(1).toUpperCase() : null;
    }

    private static String value(JsonNode c, String key) {
        String v = c.path(key).asText("").trim();
        return v.isEmpty() ? null : v;
    }
}
