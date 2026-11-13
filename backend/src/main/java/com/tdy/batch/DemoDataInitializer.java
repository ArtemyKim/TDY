package com.tdy.batch;

import java.io.InputStream;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.core.annotation.Order;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.tdy.domain.chat.service.ChatService;
import com.tdy.domain.routine.dto.RoutinePlace;
import com.tdy.domain.routine.dto.Routine;
import com.tdy.domain.routine.dto.RoutineInput;
import com.tdy.domain.routine.dto.RoutineInput.ItineraryChoice;
import com.tdy.domain.routine.service.RoutineService;
import com.tdy.domain.transit.dto.Itinerary;
import com.tdy.domain.transit.dto.Leg;
import com.tdy.domain.transit.dto.LegPoint;
import com.tdy.domain.transit.service.LegMatcher;
import com.tdy.domain.transit.service.TransitService;
import com.tdy.infra.external.kakao.KakaoTransitClient;
import com.tdy.infra.external.kakao.KakaoTransitParser;
import com.tdy.global.common.TimeUtil;

/**
 * 데모 데이터 초기화 (DB.md §V2 시드 중 SQL 로 넣지 않는 부분). MasterDataLoader(@Order 1) 다음, IncidentCollectJob(@Order 3) 전에 돈다.
 *  - 데모 계정 demo / demo1234! (닉네임 데모, demo@tdy.app) — BCrypt 해시를 기동 시 PasswordEncoder 로 만들어 넣는다 (없을 때만)
 *  - 데모 루틴 2개 (없을 때만): 출근 집(고촌) → 회사(충정로) — 저장된 카카오 응답(resources/demo)으로 1004·G6005 경로 2개 선택, 09:00
 *                            퇴근 회사 → 집 18:30 — 경로 API(카카오 또는 MOCK)로 받은 첫 경로
 *  - 데모 메신저 글 몇 건 (데모 계정 소유, 정류장 232000356·112000430) — 24시간 지나 지워지면 다음 기동 때 다시 만든다
 *  - 이례상황은 시드하지 않는다 — IncidentCollectJob(SPATIC) · TopisAccCollectJob(TOPIS) 이 실데이터를 수집한다
 */
@Component
public class DemoDataInitializer {

    private static final Logger log = LoggerFactory.getLogger(DemoDataInitializer.class);

    static final String DEMO_LOGIN = "demo";
    static final String DEMO_PASSWORD = "demo1234!";
    static final String STOP_HOME = "232000356";     // 고촌 (메신저 데모 글용)
    static final String STOP_WORK = "112000430";     // 충정로역
    /** 데모 루틴에 넣을 노선: 1004(232000073), G6005(232000118) */
    static final List<String> DEMO_ROUTES = List.of("232000073", "232000118");
    static final double HOME_LAT = 37.6012, HOME_LNG = 126.7700;   // 집 (고촌 정류장 근처)
    static final double WORK_LAT = 37.5615, WORK_LNG = 126.9645;   // 회사 (충정로역 근처)
    static final List<String> WEEKDAYS = List.of("MON", "TUE", "WED", "THU", "FRI");

    private final JdbcTemplate jdbc;
    private final PasswordEncoder passwordEncoder;
    private final ChatService chatService;
    private final RoutineService routineService;
    private final TransitService transitService;
    private final LegMatcher legMatcher;
    private final ObjectMapper om;

    public DemoDataInitializer(JdbcTemplate jdbc, PasswordEncoder passwordEncoder, ChatService chatService,
                               RoutineService routineService, TransitService transitService, LegMatcher legMatcher, ObjectMapper om) {
        this.jdbc = jdbc;
        this.passwordEncoder = passwordEncoder;
        this.chatService = chatService;
        this.routineService = routineService;
        this.transitService = transitService;
        this.legMatcher = legMatcher;
        this.om = om;
    }

    @EventListener(ApplicationReadyEvent.class)
    @Order(2)
    public void onStartup() {
        try {
            long userId = ensureDemoUser();
            ensureDemoRoutines(userId);
            ensureDemoChat(userId);
        } catch (Exception e) {
            log.error("[데모] 초기화 실패 — 서버는 계속 뜨지만 데모 계정/루틴이 없을 수 있습니다", e);
        }
    }

    /** 데모 계정이 없으면 만든다. 반환 = user id */
    long ensureDemoUser() {
        Long id = jdbc.query("SELECT id FROM users WHERE login_id = ?", rs -> rs.next() ? rs.getLong(1) : null, DEMO_LOGIN);
        if (id != null) return id;
        jdbc.update("INSERT INTO users (login_id, password_hash, email, nickname, role, agree_location) VALUES (?,?,?,?,?,true)",
                DEMO_LOGIN, passwordEncoder.encode(DEMO_PASSWORD), "demo@tdy.app", "데모", "ROLE_USER");
        id = jdbc.query("SELECT id FROM users WHERE login_id = ?", rs -> rs.next() ? rs.getLong(1) : null, DEMO_LOGIN);
        log.info("[데모] 계정 생성: {} / {}", DEMO_LOGIN, DEMO_PASSWORD);
        return id;
    }

    /**
     * 데모 루틴 (없을 때만):
     *  - 출근: 집(고촌) → 회사(충정로). 외부 API 없이도 실제 카카오 응답 모양을 쓰기 위해 resources/demo/kakao_gochon_to_chungjeongno.json
     *          (실제 응답 저장본)을 파싱·매칭해 1004 단독 경로와 G6005 단독 경로 2개를 선택한 루틴으로 만든다. 09:00 탑승
     *  - 퇴근: 회사 → 집 18:30. 저장된 응답이 없어 TransitService(카카오 키가 있으면 카카오, 없으면 MOCK) 로 경로를 받아 첫 경로를 쓴다
     */
    void ensureDemoRoutines(long userId) {
        Integer n = jdbc.queryForObject("SELECT COUNT(*) FROM routines WHERE user_id = ?", Integer.class, userId);
        if (n != null && n > 0) return;
        RoutinePlace home = new RoutinePlace("집 (고촌)", HOME_LAT, HOME_LNG);
        RoutinePlace work = new RoutinePlace("회사 (충정로)", WORK_LAT, WORK_LNG);
        try {
            List<ItineraryChoice> go = demoCommuteChoices(home, work);
            if (go.isEmpty()) {
                log.warn("[데모] 저장된 카카오 응답에서 1004/G6005 경로를 매칭하지 못해 출근 루틴을 만들지 않습니다 (마스터 데이터 확인)");
            } else {
                Routine r = routineService.create(userId, new RoutineInput("출근", home, work, go, "09:00", 0, 10, WEEKDAYS, "08:30",
                        true, true, true, true, true, true));
                log.info("[데모] 출근 루틴 #{} 생성 (경로 {}개)", r.getId(), go.size());
            }
        } catch (Exception e) {
            log.warn("[데모] 출근 루틴 생성 실패: {}", e.toString());
        }
        try {
            List<Itinerary> back = transitService.search(work.lat(), work.lng(), work.name(), home.lat(), home.lng(), home.name(), null).itineraries();
            Itinerary first = back.stream().filter(it -> "BUS".equals(it.firstMode())).findFirst().orElse(null);
            if (first != null) {
                Routine r = routineService.create(userId, new RoutineInput("퇴근", work, home, List.of(new ItineraryChoice(first, Map.of())),
                        "18:30", 0, 10, WEEKDAYS, "18:00", true, true, true, true, true, true));
                log.info("[데모] 퇴근 루틴 #{} 생성 ({})", r.getId(), first.summary());
            }
        } catch (Exception e) {
            log.warn("[데모] 퇴근 루틴 생성 실패 (경로 조회 불가): {}", e.toString());
        }
    }

    /** 저장된 카카오 응답 → 매칭 → 1004·G6005 가 단독으로 들어 있는 경로 (첫·끝 도보는 직선으로) */
    List<ItineraryChoice> demoCommuteChoices(RoutinePlace home, RoutinePlace work) throws Exception {
        JsonNode root;
        try (InputStream in = new ClassPathResource("demo/kakao_gochon_to_chungjeongno.json").getInputStream()) {
            root = om.readTree(in);
        }
        LegPoint origin = new LegPoint(home.name(), null, home.lat(), home.lng());
        LegPoint dest = new LegPoint(work.name(), null, work.lat(), work.lng());
        List<ItineraryChoice> out = new ArrayList<>();
        for (Itinerary it : KakaoTransitParser.parse(root, home.name(), work.name())) {
            List<Leg> legs = legMatcher.matchAll(it.legs());
            Leg first = legs.get(0);
            if (first.isBus() && first.routes().size() == 1 && first.routes().get(0).isMatched()
                    && DEMO_ROUTES.contains(first.routes().get(0).routeId())) {
                List<Leg> withWalk = new ArrayList<>();
                withWalk.add(KakaoTransitClient.straightWalk(origin, first.from()));
                withWalk.addAll(legs);
                Leg last = legs.get(legs.size() - 1);
                withWalk.add(KakaoTransitClient.straightWalk(last.to(), dest));
                int total = withWalk.stream().mapToInt(Leg::min).sum();
                Itinerary snap = new Itinerary(it.id(), Math.max(total, it.totalMin()), it.distanceM(), null, it.transfers(), it.fare(), it.fareMax(),
                        "BUS", null, withWalk);
                out.add(new ItineraryChoice(snap, Map.of("1", List.of(first.routes().get(0).routeId()))));
            }
        }
        return out;
    }

    /** 데모 계정의 글이 하나도 없으면 프로토타입 말풍선을 흉내 낸 글을 만든다 */
    void ensureDemoChat(long userId) {
        Integer n = jdbc.queryForObject("SELECT COUNT(*) FROM chat_messages WHERE user_id = ?", Integer.class, userId);
        if (n != null && n > 0) return;
        if (!exists("stops", "stop_id", STOP_HOME) || !exists("stops", "stop_id", STOP_WORK)) return;
        LocalDate today = TimeUtil.today();
        String[][] msgs = {
                { STOP_HOME, "1004 방금 장릉입구 지났다는데 자리 있나요?" },
                { STOP_HOME, "앞차 거의 만석이었어요. 다음 차 타는 게 나을 듯" },
                { STOP_HOME, "G6005 7분 뒤라는데 그거 타려고요. 좌석 18석 뜸" },
                { STOP_WORK, "광화문 집회 때문에 세종대로 막힘, 서대문에서 내리세요" },
                { STOP_WORK, "퇴근 1004 줄 길어요 10명 넘음" },
        };
        int i = 0;
        for (String[] m : msgs) {
            var nick = chatService.nicknameFor(userId, m[0], today);
            // 생성 시각을 조금씩 과거로 두어 대화처럼 보이게 한다
            jdbc.update("INSERT INTO chat_messages (stop_id, user_id, nickname, avatar_color, content, created_at) "
                    + "VALUES (?,?,?,?,?, now() - (? * interval '1 minute'))",
                    m[0], userId, nick.getNickname(), nick.getAvatarColor(), m[1], (msgs.length - i) * 7);
            i++;
        }
        log.info("[데모] 메신저 글 {}건 생성", msgs.length);
    }

    private boolean exists(String table, String col, String value) {
        Integer n = jdbc.queryForObject("SELECT COUNT(*) FROM " + table + " WHERE " + col + " = ?", Integer.class, value);
        return n != null && n > 0;
    }
}
