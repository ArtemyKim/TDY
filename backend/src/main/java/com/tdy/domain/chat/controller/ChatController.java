package com.tdy.domain.chat.controller;

import java.security.Principal;
import java.util.List;
import java.util.Map;

import org.springframework.messaging.handler.annotation.MessageMapping;
import org.springframework.messaging.handler.annotation.Payload;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.tdy.domain.chat.dto.ActiveChatStop;
import com.tdy.domain.chat.dto.ChatLikeResult;
import com.tdy.domain.chat.dto.ChatMe;
import com.tdy.domain.chat.dto.ChatMessage;
import com.tdy.domain.chat.dto.ChatSendRequest;
import com.tdy.domain.chat.dto.ChatWriteOptions;
import com.tdy.domain.chat.service.ChatService;
import com.tdy.domain.chat.service.ChatTemplates;
import com.tdy.domain.chat.service.ChatTrustService;
import com.tdy.global.exception.BusinessException;
import com.tdy.global.exception.ErrorCode;
import com.tdy.global.exception.ErrorResponse;
import com.tdy.global.security.UserPrincipal;

/**
 * 익명 메신저 (API.md §12, 정류장별)
 * - REST:  GET  /api/chat/messages?stopId= | ?stopIds=a,b (주변 정류장 묶음 = "전체" 탭) | ?all=true
 *          (최근 24h, ≤100, 비회원 읽기 가능, mine·liked 는 JWT 있을 때 계산)
 *          GET  /api/chat/stops/active → [{ stopId, name, count }]
 *          GET  /api/chat/templates → 원탭 메시지 문구 (종류·유효시간·노선 선택 여부)
 *          POST/DELETE /api/chat/messages/{id}/like 🔒 → 👍 도움됐어요 / 취소
 *          DELETE /api/chat/messages/{id} 🔒 → 내가 쓴 글 지우기 (/topic/chat/deleted 로 알린다)
 *          GET  /api/chat/me 🔒 → 내 참여 상태 (신뢰도 구간·광고 제거권·주간 집계)
 * - STOMP: SEND /app/chat { stopId, content, lat, lng } 🔒 → /topic/chat/stop/{stopId} 와 /topic/chat/all 로 브로드캐스트(mine=false)
 *          보낸 사람에게는 /user/queue/chat 으로 mine=true 사본
 *          👍 수가 바뀌면 /topic/chat/likes 로 { id, likeCount }
 *          오류(CHAT_TOO_FAR 등)는 /user/queue/errors 로 { code, message }
 */
@RestController
public class ChatController {

    /** "전체" 탭이 한 번에 묶어 볼 수 있는 정류장 수 상한 */
    private static final int MAX_STOP_IDS = 50;

    private final ChatService chatService;
    private final ChatTrustService trustService;
    private final SimpMessagingTemplate messaging;

    public ChatController(ChatService chatService, ChatTrustService trustService, SimpMessagingTemplate messaging) {
        this.chatService = chatService;
        this.trustService = trustService;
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

    /** 글쓰기 선택지 — 직접 쓸 때 고르는 종류 + 원탭 문구. 둘 다 서버가 소유한다 (유효시간을 서버가 정하므로) */
    @GetMapping("/api/chat/templates")
    public ChatWriteOptions templates() {
        return ChatTemplates.writeOptions();
    }

    /** 내 참여 상태 🔒 — 신뢰도 점수는 내려주지 않고 구간·제한·광고 제거권만 */
    @GetMapping("/api/chat/me")
    public ChatMe me(@AuthenticationPrincipal UserPrincipal me) {
        if (me == null) throw new BusinessException(ErrorCode.UNAUTHORIZED);
        return trustService.me(me.id());
    }

    /** 👍 도움됐어요 🔒 — 한 계정이 한 글에 한 번. 바뀐 수는 모두에게 알린다 */
    @PostMapping("/api/chat/messages/{id}/like")
    public ChatLikeResult like(@PathVariable long id, @AuthenticationPrincipal UserPrincipal me) {
        if (me == null) throw new BusinessException(ErrorCode.UNAUTHORIZED);
        return broadcast(chatService.like(me.id(), id));
    }

    /** 👍 취소 🔒 — 화면에서 한 번 더 누르면 여기로 온다 */
    @DeleteMapping("/api/chat/messages/{id}/like")
    public ChatLikeResult unlike(@PathVariable long id, @AuthenticationPrincipal UserPrincipal me) {
        if (me == null) throw new BusinessException(ErrorCode.UNAUTHORIZED);
        return broadcast(chatService.unlike(me.id(), id));
    }

    /** 내 글 지우기 🔒 — 글쓴이 본인만. 지워진 id 를 모두에게 알려 화면에서도 사라지게 한다 */
    @DeleteMapping("/api/chat/messages/{id}")
    public Map<String, Object> remove(@PathVariable long id, @AuthenticationPrincipal UserPrincipal me) {
        if (me == null) throw new BusinessException(ErrorCode.UNAUTHORIZED);
        chatService.delete(me.id(), id);
        messaging.convertAndSend("/topic/chat/deleted", Map.of("id", id));
        return Map.of("id", id, "deleted", true);
    }

    /** 다른 사람 화면의 👍 수도 따라 바뀌게 (liked 는 보는 사람마다 다르므로 false 로 보낸다) */
    private ChatLikeResult broadcast(ChatLikeResult r) {
        messaging.convertAndSend("/topic/chat/likes", new ChatLikeResult(r.id(), r.likeCount(), false));
        return r;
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
            // 보낸 사람에게만 mine=true 사본을 한 번 더 보낸다.
            // 브로드캐스트는 익명이라 작성자를 알 수 있는 값이 없으므로(userId 비공개), 화면이 "내 글" 을 추측하지 않고
            // 이 사본으로 확실히 판단한다 → 내 글은 항상 오른쪽, 남의 글은 항상 왼쪽
            messaging.convertAndSendToUser(principal.getName(), "/queue/chat", mineCopy(saved));
        } catch (BusinessException e) {
            messaging.convertAndSendToUser(principal.getName(), "/queue/errors",
                    new ErrorResponse(e.getErrorCode().name(), e.getMessage()));
        }
    }

    /** 브로드캐스트와 내용은 같고 mine 만 true 인 사본 (작성자 본인에게 보낼 것) */
    private static ChatMessage mineCopy(ChatMessage m) {
        ChatMessage c = new ChatMessage();
        c.setId(m.getId());
        c.setStopId(m.getStopId());
        c.setStopName(m.getStopName());
        c.setStopNumber(m.getStopNumber());
        c.setNickname(m.getNickname());
        c.setAvatarColor(m.getAvatarColor());
        c.setContent(m.getContent());
        c.setCreatedAt(m.getCreatedAt());
        c.setKind(m.getKind());
        c.setAuthorScore(m.getAuthorScore()); // ✓·접기 표시가 내 글에서도 같게
        c.setMine(true);
        return c;
    }

    private static UserPrincipal toUser(Principal principal) {
        if (principal instanceof Authentication auth && auth.getPrincipal() instanceof UserPrincipal up) return up;
        return null;
    }
}
