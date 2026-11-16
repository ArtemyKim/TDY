package com.tdy.domain.chat.controller;

import java.security.Principal;
import java.util.List;

import org.springframework.messaging.handler.annotation.MessageMapping;
import org.springframework.messaging.handler.annotation.Payload;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.tdy.domain.chat.dto.ActiveChatStop;
import com.tdy.domain.chat.dto.ChatMessage;
import com.tdy.domain.chat.dto.ChatSendRequest;
import com.tdy.domain.chat.service.ChatService;
import com.tdy.global.exception.BusinessException;
import com.tdy.global.exception.ErrorCode;
import com.tdy.global.exception.ErrorResponse;
import com.tdy.global.security.UserPrincipal;

/**
 * 익명 메신저 (API.md §12, 정류장별)
 * - REST:  GET /api/chat/messages?stopId= | ?stopIds=a,b (주변 정류장 묶음 = "전체" 탭) | ?all=true
 *          (최근 24h, ≤100, 비회원 읽기 가능, mine 은 JWT 있을 때 계산)
 *          GET /api/chat/stops/active → [{ stopId, name, count }]
 * - STOMP: SEND /app/chat { stopId, content, lat, lng } 🔒 → /topic/chat/stop/{stopId} 와 /topic/chat/all 로 브로드캐스트(mine=false)
 *          보낸 사람에게는 /user/queue/chat 으로 mine=true 사본
 *          오류(CHAT_TOO_FAR 등)는 /user/queue/errors 로 { code, message }
 */
@RestController
public class ChatController {

    /** "전체" 탭이 한 번에 묶어 볼 수 있는 정류장 수 상한 */
    private static final int MAX_STOP_IDS = 50;

    private final ChatService chatService;
    private final SimpMessagingTemplate messaging;

    public ChatController(ChatService chatService, SimpMessagingTemplate messaging) {
        this.chatService = chatService;
        this.messaging = messaging;
    }

    @GetMapping("/api/chat/messages")
    public List<ChatMessage> messages(@RequestParam(required = false) String stopId,
                                      @RequestParam(required = false) List<String> stopIds,
                                      @RequestParam(required = false, defaultValue = "false") boolean all,
                                      @AuthenticationPrincipal UserPrincipal me) {
        if (!all && (stopId == null || stopId.isBlank()) && (stopIds == null || stopIds.isEmpty())) {
            throw new BusinessException(ErrorCode.VALIDATION_ERROR, "stopId, stopIds 또는 all=true 가 필요합니다.");
        }
        if (stopIds != null && stopIds.size() > MAX_STOP_IDS) stopIds = stopIds.subList(0, MAX_STOP_IDS);
        return chatService.recent(all ? null : stopId, all ? null : stopIds, me == null ? null : me.id());
    }

    @GetMapping("/api/chat/stops/active")
    public List<ActiveChatStop> activeStops() {
        return chatService.activeStops();
    }

    @MessageMapping("/chat")
    public void send(@Payload ChatSendRequest req, Principal principal) {
        UserPrincipal user = toUser(principal);
        if (user == null) {
            // 익명 사용자는 구독만 가능 (StompAuthInterceptor 에서도 막지만 이중 방어)
            throw new BusinessException(ErrorCode.UNAUTHORIZED);
        }
        try {
            ChatMessage saved = chatService.send(user.id(), req);
            messaging.convertAndSend("/topic/chat/stop/" + saved.getStopId(), saved);
            messaging.convertAndSend("/topic/chat/all", saved);
            // 보낸 사람에게만 mine=true 사본을 따로 보낸다 — 브로드캐스트에는 작성자를 알 수 있는 값이 없으므로(익명),
            // 받는 쪽이 "내 글"인지 추측하지 않고 이 사본으로 확실히 판단한다 (내 글은 오른쪽 말풍선)
            messaging.convertAndSendToUser(principal.getName(), "/queue/chat", mineCopy(saved));
        } catch (BusinessException e) {
            messaging.convertAndSendToUser(principal.getName(), "/queue/errors",
                    new ErrorResponse(e.getErrorCode().name(), e.getMessage()));
        }
    }

    /** 브로드캐스트와 같은 내용에 mine 만 true 인 사본 (작성자 본인에게 보낼 것) */
    private static ChatMessage mineCopy(ChatMessage m) {
        ChatMessage c = new ChatMessage();
        c.setId(m.getId());
        c.setStopId(m.getStopId());
        c.setStopName(m.getStopName());
        c.setNickname(m.getNickname());
        c.setAvatarColor(m.getAvatarColor());
        c.setContent(m.getContent());
        c.setCreatedAt(m.getCreatedAt());
        c.setMine(true);
        return c;
    }

    private static UserPrincipal toUser(Principal principal) {
        if (principal instanceof Authentication auth && auth.getPrincipal() instanceof UserPrincipal up) return up;
        return null;
    }
}
