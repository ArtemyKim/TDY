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

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.tdy.domain.chat.dto.ActiveChatStop;
import com.tdy.domain.chat.dto.ChatKind;
import com.tdy.domain.chat.dto.ChatLikeResult;
import com.tdy.domain.chat.dto.ChatMessage;
import com.tdy.domain.chat.dto.ChatNickname;
import com.tdy.domain.chat.dto.ChatSendRequest;
import com.tdy.domain.chat.dto.ChatTrust;
import com.tdy.domain.chat.mapper.ChatMapper;
import com.tdy.domain.notification.service.PushService;
import com.tdy.domain.stop.dto.Stop;
import com.tdy.domain.stop.mapper.StopMapper;
import com.tdy.global.common.GeoUtil;
import com.tdy.global.common.TimeUtil;
import com.tdy.global.config.TdyProperties;
import com.tdy.global.exception.BusinessException;
import com.tdy.global.exception.ErrorCode;
import com.tdy.infra.push.PushPayload;

/**
 * 익명 메신저 서비스 (API.md §12, DESIGN.md §4).
 * - 글쓰기: 사용자 좌표와 정류장 좌표 거리 ≤ tdy.chat.radius-m(100m) 아니면 CHAT_TOO_FAR
 * - 글 종류: 글 내용을 원탭 문구 목록({@link ChatTemplates})과 맞춰 서버가 정한다 → 유효시간·정보성 여부
 * - 닉네임: (사용자, 정류장, 날짜)마다 형용사+명사 랜덤 조합("파란우산")과 6색 팔레트 아바타색을 만들어 chat_nicknames 에 저장 → 같은 날 같은 정류장에서는 유지
 * - 읽기: 최근 24시간(tdy.chat.ttl-hours), 최대 100건, 비회원도 가능. mine 은 JWT 사용자와 같은 글
 * - 👍 도움됐어요: 한 계정이 한 글에 한 번, 유효시간이 지난 제보에는 누를 수 없다. 10개 단위마다 작성자에게 푸시
 */
@Service
public class ChatService {

    private static final Logger log = LoggerFactory.getLogger(ChatService.class);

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
    private final ChatTrustService trust;
    private final PushService push;

    /** 도배 방지용 메모리 상태 (서버를 다시 켜면 초기화된다): 사용자별 최근 1분 전송 시각 */
    private final Map<Long, Deque<Instant>> sendTimes = new ConcurrentHashMap<>();
    /** 사용자별 마지막으로 보낸 내용과 그 시각 — 같은 내용 반복 전송 차단 */
    /** 키는 "userId|stopId" — 같은 내용인지는 정류장마다 따로 본다 (원탭 문구가 고정이라 옆 정류장까지 막으면 안 된다) */
    private final Map<String, String> lastContent = new ConcurrentHashMap<>();
    private final Map<String, Instant> lastContentAt = new ConcurrentHashMap<>();
    /** 키는 "userId|stopId|content" — 같은 내용 도배(5분 안 3회) 판정용 전송 시각들 */
    private final Map<String, Deque<Instant>> sameWindow = new ConcurrentHashMap<>();

    public ChatService(ChatMapper chatMapper, StopMapper stopMapper, TdyProperties props,
                       ChatTrustService trust, PushService push) {
        this.chatMapper = chatMapper;
        this.stopMapper = stopMapper;
        this.props = props;
        this.trust = trust;
        this.push = push;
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
        List<ChatMessage> list = chatMapper.findRecent(stopId, ids, since(), MAX_MESSAGES, viewerId);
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
        // 원탭 문구와 글자가 같으면 그 종류로 고정하고(위장 불가), 직접 쓴 글이면 쓴 사람이 고른 종류를 쓴다.
        // 종류는 유효시간만 정하고, 자유글 제한은 "직접 쓴 글인가"(typed)로 따로 본다 → 종류를 바꿔 피할 수 없다
        ChatKind matched = ChatTemplates.matched(content);
        boolean typed = matched == null;
        ChatKind kind = typed ? ChatKind.of(req.kind()) : matched;
        ChatTrust myTrust = trust.checkWritable(userId, typed); // 도배 제재 중·자유글 제한 구간
        if (checkRate(userId, stop.getStopId(), content)) { // 도배·연타 방지 (원탭 메시지 포함)
            trust.penalizeSpam(userId);
            throw new BusinessException(ErrorCode.CHAT_WRITE_BLOCKED,
                    "같은 내용을 반복해서 올려 " + props.getChat().getSpamBlockMinutes() + "분 동안 글쓰기가 제한돼요.");
        }

        ChatNickname nick = nicknameFor(userId, stop.getStopId(), TimeUtil.today());
        ChatMessage m = new ChatMessage();
        m.setStopId(stop.getStopId());
        m.setStopName(stop.getName());
        m.setStopNumber(stop.getStopNumber()); // 같은 이름 정류장 구분용
        m.setUserId(userId);
        m.setNickname(nick.getNickname());
        m.setAvatarColor(nick.getAvatarColor());
        m.setContent(content);
        m.setKind(kind.name());
        m.setTyped(typed);
        m.setAuthorScore(myTrust.getScore()); // 말풍선의 ✓(80~100)·접기(30~49)
        chatMapper.insert(m);
        if (m.getCreatedAt() == null) m.setCreatedAt(OffsetDateTime.now());
        trust.countPost(userId); // 주간 요약 "이번 주 제보 n건" (직접 쓴 글도 제보로 센다)
        m.setMine(false); // 브로드캐스트용. 작성자에게는 컨트롤러가 mine=true 사본을 따로 보낸다
        return m;
    }

    /**
     * 👍 도움됐어요 (API.md §12). 한 계정이 한 글에 한 번, 취소는 없다.
     * - 내 글에는 누를 수 없다
     * - 유효시간이 지난 제보에는 누를 수 없다 (규칙: "유효시간이 지난 제보는 👍을 더 받을 수 없습니다")
     * - 👍 이 10개 단위를 넘으면 작성자에게 "n명에게 도움이 됐어요" 푸시, 처음 10개를 넘은 정보성 제보는 신뢰도 +1
     */
    @Transactional
    public ChatLikeResult like(long userId, long messageId) {
        ChatMessage m = chatMapper.findById(messageId);
        if (m == null) throw new BusinessException(ErrorCode.NOT_FOUND, "글을 찾을 수 없어요.");
        if (m.getUserId() == null) {
            throw new BusinessException(ErrorCode.CHAT_LIKE_NOT_ALLOWED, "글쓴이가 없는 글이에요.");
        }
        if (m.getUserId() == userId) {
            throw new BusinessException(ErrorCode.CHAT_LIKE_NOT_ALLOWED, "내 글에는 누를 수 없어요.");
        }
        ChatKind kind = ChatKind.of(m.getKind());
        if (isStale(m, kind)) {
            throw new BusinessException(ErrorCode.CHAT_LIKE_NOT_ALLOWED,
                    "유효시간(" + kind.getValidMin() + "분)이 지난 정보예요.");
        }
        int inserted = chatMapper.insertLike(messageId, userId, m.getUserId(), kind.name());
        int count = chatMapper.countLikes(messageId);
        if (inserted == 0) return new ChatLikeResult(messageId, count, true); // 이미 누른 사람

        int step = props.getChat().getHelpfulStep();
        int notified = m.getNotifiedLikes();
        // 원탭이든 직접 쓴 글이든 똑같이 센다 — 좋은 제보를 직접 써도 손해 보지 않게.
        // 잡담은 👍 를 못 받으므로 여기까지 오지 않는다
        int reached = (count / step) * step;
        boolean crossed = reached > notified;
        chatMapper.updateLikes(messageId, count, crossed ? reached : notified);
        if (crossed) {
            if (notified < step) trust.recoverVerified(m.getUserId()); // 검증된 제보로 보고 회복 +1
            notifyHelpful(m, reached);
        }
        return new ChatLikeResult(messageId, count, true);
    }

    /**
     * 👍 취소 — 잘못 누른 것을 되돌린다 (한 번 더 누르면 취소).
     * 이미 보낸 도움 알림과 그때 올라간 신뢰도는 되돌리지 않는다(알림은 `notified_likes` 가 최고 기록을 들고 있어
     * 취소했다 다시 눌러도 다시 가지 않는다). 유효시간이 지난 글도 **취소는 된다** — 막으면 잘못 누른 채로 갇힌다.
     */
    @Transactional
    public ChatLikeResult unlike(long userId, long messageId) {
        ChatMessage m = chatMapper.findById(messageId);
        if (m == null) throw new BusinessException(ErrorCode.NOT_FOUND, "글을 찾을 수 없어요.");
        chatMapper.deleteLike(messageId, userId);
        int count = chatMapper.countLikes(messageId);
        // 실제 수와 캐시가 다르면 맞춘다 (탈퇴로 👍 이 함께 지워진 경우 등)
        if (count != m.getLikeCount()) chatMapper.updateLikes(messageId, count, m.getNotifiedLikes());
        return new ChatLikeResult(messageId, count, false);
    }

    /**
     * 내가 쓴 글 지우기 (API.md §12) — 글쓴이 본인만. 잘못 올린 제보를 거두는 용도라 되돌리기는 없다.
     * 그 글에 달린 👍 도 함께 지운다 (지운 글로 광고 제거권이 계속 쌓이지 않게).
     * 주간 요약의 "제보 n건" 은 이미 센 값이라 줄이지 않는다.
     */
    @Transactional
    public void delete(long userId, long messageId) {
        ChatMessage m = chatMapper.findById(messageId);
        if (m == null) throw new BusinessException(ErrorCode.NOT_FOUND, "글을 찾을 수 없어요.");
        if (m.getUserId() == null || m.getUserId() != userId) {
            throw new BusinessException(ErrorCode.FORBIDDEN, "내가 쓴 글만 지울 수 있어요.");
        }
        if (chatMapper.deleteMine(messageId, userId) == 0) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "글을 찾을 수 없어요.");
        }
        chatMapper.deleteLikesOf(messageId);
    }

    /** 유효시간이 지난 글인가 (화면은 흐리게 + "지난 정보", 👍 은 받지 않는다) */
    public static boolean isStale(ChatMessage m, ChatKind kind) {
        if (m.getCreatedAt() == null) return false;
        return m.getCreatedAt().plusMinutes(kind.getValidMin()).isBefore(OffsetDateTime.now());
    }

    /** "내 제보가 n명에게 도움이 됐어요" 푸시. 광고 제거권이 가까우면 남은 👍 수를 함께 알려 준다 */
    private void notifyHelpful(ChatMessage m, int reached) {
        if (push == null || m.getUserId() == null) return;
        try {
            StringBuilder body = new StringBuilder(reached + "명에게 도움이 됐어요");
            if (m.getStopName() != null) body.append(" · ").append(m.getStopName());
            int need = props.getChat().getAdFreeWeekLikes() - trust.likesReceived(m.getUserId(), 7);
            if (need > 0 && need <= props.getChat().getAdFreeNearLikes()) {
                body.append(" · 광고 제거까지 👍 ").append(need).append("개 남았어요");
            }
            push.send(m.getUserId(), PushPayload.chatHelpful(m.getStopId(), "내 제보가 도움이 됐어요", body.toString()));
        } catch (Exception e) {
            log.warn("[메신저] 도움 알림 발송 실패: {}", e.toString());
        }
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
     * 도배·연타 방지 (API.md §12) — 최소 간격·분당 건수는 사용자 단위, 같은 내용 반복은 (사용자, 정류장) 단위로 본다.
     * 원탭 메시지도 같은 경로로 들어오므로 버튼 연타가 여기서 막힌다.
     *
     * @return true 면 **같은 내용 도배**(5분 안 3회) — 호출한 쪽이 신뢰도 제재를 적용한다.
     *         간격·분당 건수·같은 내용 60초에 걸리면 CHAT_TOO_FAST 를 던진다 (제재 없음)
     */
    public boolean checkRate(long userId, String stopId, String content) {
        Instant now = Instant.now();
        TdyProperties.Chat chat = props.getChat();
        String sameKey = userId + "|" + stopId;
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
            // 같은 내용 도배: 5분 안에 같은 내용을 spam-count(3)번째로 보내려 하면 제재 대상
            Deque<Instant> window = sameWindow.computeIfAbsent(sameKey + "|" + content, k -> new ArrayDeque<>());
            window.removeIf(t -> t.isBefore(now.minusSeconds(chat.getSpamWindowSeconds())));
            if (window.size() >= chat.getSpamCount() - 1) return true;

            times.addLast(now);
            window.addLast(now);
            lastContent.put(sameKey, content);
            lastContentAt.put(sameKey, now);
            return false;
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

    /** 배치: TTL 지난 글과 어제 이전 닉네임, 30일 지난 👍 기록 삭제 */
    @Transactional
    public int cleanup() {
        int n = chatMapper.deleteBefore(since());
        chatMapper.deleteNicknamesBefore(TimeUtil.today().minusDays(1));
        // 👍 은 글보다 오래 남긴다 — 광고 제거권이 최근 30일을 보기 때문. 창을 넘긴 것만 지운다
        chatMapper.deleteLikesBefore(OffsetDateTime.now().minusDays(31));
        pruneRateLimits();
        return n;
    }

    /** 오래 전에 글을 쓴 사용자의 도배 방지 기록을 비운다 (메모리 누적 방지) */
    private void pruneRateLimits() {
        Instant cutoff = Instant.now().minusSeconds(Math.max(300, props.getChat().getSpamWindowSeconds()));
        sendTimes.entrySet().removeIf(e -> {
            Deque<Instant> q = e.getValue();
            synchronized (q) {
                Instant last = q.peekLast();
                return last == null || last.isBefore(cutoff);
            }
        });
        lastContentAt.entrySet().removeIf(e -> e.getValue().isBefore(cutoff));
        lastContent.keySet().removeIf(k -> !lastContentAt.containsKey(k));
        sameWindow.entrySet().removeIf(e -> {
            Deque<Instant> q = e.getValue();
            Instant last = q.peekLast();
            return last == null || last.isBefore(cutoff);
        });
    }
}
