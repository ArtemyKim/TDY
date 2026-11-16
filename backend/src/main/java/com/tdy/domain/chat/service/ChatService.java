package com.tdy.domain.chat.service;

import java.security.SecureRandom;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.tdy.domain.chat.dto.ActiveChatStop;
import com.tdy.domain.chat.dto.ChatMessage;
import com.tdy.domain.chat.dto.ChatNickname;
import com.tdy.domain.chat.dto.ChatSendRequest;
import com.tdy.domain.chat.mapper.ChatMapper;
import com.tdy.domain.stop.dto.Stop;
import com.tdy.domain.stop.mapper.StopMapper;
import com.tdy.global.common.GeoUtil;
import com.tdy.global.common.TimeUtil;
import com.tdy.global.config.TdyProperties;
import com.tdy.global.exception.BusinessException;
import com.tdy.global.exception.ErrorCode;

/**
 * 익명 메신저 서비스 (API.md §12, DESIGN.md §4).
 * - 글쓰기: 사용자 좌표와 정류장 좌표 거리 ≤ tdy.chat.radius-m(100m) 아니면 CHAT_TOO_FAR
 * - 닉네임: (사용자, 정류장, 날짜)마다 형용사+명사 랜덤 조합("파란우산")과 6색 팔레트 아바타색을 만들어 chat_nicknames 에 저장 → 같은 날 같은 정류장에서는 유지
 * - 읽기: 최근 24시간(tdy.chat.ttl-hours), 최대 100건, 비회원도 가능. mine 은 JWT 사용자와 같은 글
 */
@Service
public class ChatService {

    public static final int MAX_MESSAGES = 100;
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final String[] ADJECTIVES = {
            "파란", "느린", "느긋한", "안개낀", "새벽", "빨간", "노란", "조용한", "바쁜", "졸린", "상쾌한", "따뜻한", "씩씩한", "수줍은", "반짝이는" };
    private static final String[] NOUNS = {
            "우산", "거북", "펭귄", "공기", "바람", "아침", "구름", "고양이", "참새", "라떼", "가방", "모자", "달팽이", "별빛", "버스" };
    /** 아바타 6색 (프로토타입 말풍선 색) */
    private static final String[] COLORS = { "#4472B8", "#7A8771", "#FFBE87", "#B0E6E6", "#A17800", "#C8464E" };

    private final ChatMapper chatMapper;
    private final StopMapper stopMapper;
    private final TdyProperties props;

    /** 도배 방지용 메모리 상태 (서버를 다시 켜면 초기화된다): 사용자별 최근 1분 전송 시각 */
    private final Map<Long, Deque<Instant>> sendTimes = new ConcurrentHashMap<>();
    /** 사용자별 마지막으로 보낸 내용과 그 시각 — 같은 내용 반복 전송 차단 */
    /** 키는 "userId|stopId" — 같은 내용 판정은 정류장마다 따로 본다 */
    private final Map<String, String> lastContent = new ConcurrentHashMap<>();
    private final Map<String, Instant> lastContentAt = new ConcurrentHashMap<>();

    public ChatService(ChatMapper chatMapper, StopMapper stopMapper, TdyProperties props) {
        this.chatMapper = chatMapper;
        this.stopMapper = stopMapper;
        this.props = props;
    }

    private OffsetDateTime since() {
        return OffsetDateTime.now().minusHours(props.getChat().getTtlHours());
    }

    /**
     * 최근 글 (오래된 순으로 정렬해 돌려준다). viewerId 는 비회원이면 null
     * @param stopId  정류장 하나 (게시판 아이콘으로 들어온 경우)
     * @param stopIds 정류장 묶음 — 내 주변 100m 안의 정류장들("전체" 탭). stopId·stopIds 모두 없으면 전체
     */
    public List<ChatMessage> recent(String stopId, List<String> stopIds, Long viewerId) {
        List<String> ids = (stopIds == null || stopIds.isEmpty()) ? null : stopIds;
        List<ChatMessage> list = chatMapper.findRecent(stopId, ids, since(), MAX_MESSAGES);
        for (ChatMessage m : list) m.setMine(viewerId != null && viewerId.equals(m.getUserId()));
        // DB 는 최신순으로 가져오므로 화면 표시를 위해 오래된 순으로 뒤집는다
        return list.reversed();
    }

    public List<ActiveChatStop> activeStops() {
        return chatMapper.findActiveStops(since());
    }

    @Transactional
    public ChatMessage send(long userId, ChatSendRequest req) {
        if (req.stopId() == null || req.stopId().isBlank() || req.content() == null || req.content().isBlank()) {
            throw new BusinessException(ErrorCode.VALIDATION_ERROR, "stopId, content 가 필요합니다.");
        }
        Stop stop = stopMapper.findById(req.stopId());
        if (stop == null) throw new BusinessException(ErrorCode.STOP_NOT_FOUND);
        if (req.lat() == null || req.lng() == null) throw new BusinessException(ErrorCode.CHAT_TOO_FAR, "위치 정보가 필요합니다.");
        double d = GeoUtil.distanceM(req.lat(), req.lng(), stop.getLat(), stop.getLng());
        if (d > props.getChat().getRadiusM()) {
            throw new BusinessException(ErrorCode.CHAT_TOO_FAR,
                    "정류장에서 " + props.getChat().getRadiusM() + "m 이내에서만 글을 쓸 수 있습니다. (현재 " + Math.round(d) + "m)");
        }
        String content = sanitize(req.content());
        if (content.isEmpty()) throw new BusinessException(ErrorCode.VALIDATION_ERROR, "내용이 비어 있습니다.");
        if (content.length() > props.getChat().getMaxLength()) {
            throw new BusinessException(ErrorCode.VALIDATION_ERROR,
                    "메시지는 " + props.getChat().getMaxLength() + "자까지 쓸 수 있습니다.");
        }
        checkRate(userId, stop.getStopId(), content); // 도배·연타 방지 (원탭 메시지 포함)

        ChatNickname nick = nicknameFor(userId, stop.getStopId(), TimeUtil.today());
        ChatMessage m = new ChatMessage();
        m.setStopId(stop.getStopId());
        m.setStopName(stop.getName());
        m.setUserId(userId);
        m.setNickname(nick.getNickname());
        m.setAvatarColor(nick.getAvatarColor());
        m.setContent(content);
        chatMapper.insert(m);
        if (m.getCreatedAt() == null) m.setCreatedAt(OffsetDateTime.now());
        m.setMine(false); // 브로드캐스트용. 발신자 화면은 프론트가 자기 닉네임으로 판단
        return m;
    }

    /**
     * 입력 보안 처리 — 제어문자를 공백으로 바꾸고 앞뒤 공백을 지운 뒤,
     * HTML 태그로 해석될 수 있는 &lt; &gt; 를 전각 기호로 바꾼다 (프론트는 Vue 가 한 번 더 이스케이프한다)
     */
    public static String sanitize(String raw) {
        if (raw == null) return "";
        String s = raw.replaceAll("\\p{Cntrl}", " ").replaceAll("\\s{2,}", " ").trim();
        return s.replace("<", "＜").replace(">", "＞");
    }

    /**
     * 도배·연타 방지 (FR 익명 메신저 §9) — 최소 간격·분당 건수·같은 내용 반복을 본다.
     * 원탭 메시지도 같은 경로로 들어오므로 버튼 연타가 여기서 막힌다.
     */
    public void checkRate(long userId, String stopId, String content) {
        Instant now = Instant.now();
        TdyProperties.Chat chat = props.getChat();
        String sameKey = userId + "|" + stopId; // 같은 내용 판정은 정류장마다 따로 (원탭 문구가 고정이라 옆 정류장에서 막히면 안 된다)
        Deque<Instant> times = sendTimes.computeIfAbsent(userId, k -> new ArrayDeque<>());
        synchronized (times) {
            times.removeIf(t -> t.isBefore(now.minusSeconds(60)));
            Instant last = times.peekLast();
            if (last != null && last.isAfter(now.minusSeconds(chat.getMinIntervalSeconds()))) {
                throw new BusinessException(ErrorCode.CHAT_TOO_FAST,
                        chat.getMinIntervalSeconds() + "초에 한 번씩 보낼 수 있어요.");
            }
            if (times.size() >= chat.getMaxPerMinute()) {
                throw new BusinessException(ErrorCode.CHAT_TOO_FAST,
                        "1분에 " + chat.getMaxPerMinute() + "건까지 보낼 수 있어요.");
            }
            Instant sameAt = lastContentAt.get(sameKey);
            if (content.equals(lastContent.get(sameKey)) && sameAt != null
                    && sameAt.isAfter(now.minusSeconds(chat.getSameContentSeconds()))) {
                throw new BusinessException(ErrorCode.CHAT_TOO_FAST, "이 정류장에 방금 보낸 것과 같은 내용이에요.");
            }
            times.addLast(now);
            lastContent.put(sameKey, content);
            lastContentAt.put(sameKey, now);
        }
    }

    /** (사용자, 정류장, 날짜) 닉네임을 찾고 없으면 새로 만들어 저장한다 */
    @Transactional
    public ChatNickname nicknameFor(long userId, String stopId, LocalDate date) {
        ChatNickname n = chatMapper.findNickname(userId, stopId, date);
        if (n != null) return n;
        n = new ChatNickname();
        n.setUserId(userId);
        n.setStopId(stopId);
        n.setDate(date);
        n.setNickname(randomNickname());
        n.setAvatarColor(COLORS[RANDOM.nextInt(COLORS.length)]);
        chatMapper.insertNickname(n);
        ChatNickname saved = chatMapper.findNickname(userId, stopId, date);
        return saved != null ? saved : n;
    }

    public static String randomNickname() {
        return ADJECTIVES[RANDOM.nextInt(ADJECTIVES.length)] + NOUNS[RANDOM.nextInt(NOUNS.length)];
    }

    /** 배치: TTL 지난 글과 어제 이전 닉네임 삭제 */
    @Transactional
    public int cleanup() {
        int n = chatMapper.deleteBefore(since());
        chatMapper.deleteNicknamesBefore(TimeUtil.today().minusDays(1));
        pruneRateLimits();
        return n;
    }

    /** 오래 전에 글을 쓴 사용자의 도배 방지 기록을 비운다 (메모리 누적 방지) */
    private void pruneRateLimits() {
        Instant cutoff = Instant.now().minusSeconds(300);
        sendTimes.entrySet().removeIf(e -> {
            Deque<Instant> q = e.getValue();
            synchronized (q) {
                Instant last = q.peekLast();
                return last == null || last.isBefore(cutoff);
            }
        });
        lastContentAt.entrySet().removeIf(e -> e.getValue().isBefore(cutoff));
        lastContent.keySet().removeIf(k -> !lastContentAt.containsKey(k));
    }
}
