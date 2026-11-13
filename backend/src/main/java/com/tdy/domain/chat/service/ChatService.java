package com.tdy.domain.chat.service;

import java.security.SecureRandom;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;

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

    public ChatService(ChatMapper chatMapper, StopMapper stopMapper, TdyProperties props) {
        this.chatMapper = chatMapper;
        this.stopMapper = stopMapper;
        this.props = props;
    }

    private OffsetDateTime since() {
        return OffsetDateTime.now().minusHours(props.getChat().getTtlHours());
    }

    /** 최근 글 (오래된 순으로 정렬해 돌려준다). stopId 가 null 이면 전체. viewerId 는 비회원이면 null */
    public List<ChatMessage> recent(String stopId, Long viewerId) {
        List<ChatMessage> list = chatMapper.findRecent(stopId, since(), MAX_MESSAGES);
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
        ChatNickname nick = nicknameFor(userId, stop.getStopId(), TimeUtil.today());
        ChatMessage m = new ChatMessage();
        m.setStopId(stop.getStopId());
        m.setStopName(stop.getName());
        m.setUserId(userId);
        m.setNickname(nick.getNickname());
        m.setAvatarColor(nick.getAvatarColor());
        String content = req.content().trim();
        m.setContent(content.length() > 300 ? content.substring(0, 300) : content);
        chatMapper.insert(m);
        if (m.getCreatedAt() == null) m.setCreatedAt(OffsetDateTime.now());
        m.setMine(false); // 브로드캐스트용. 발신자 화면은 프론트가 자기 닉네임으로 판단
        return m;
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
        return n;
    }
}
