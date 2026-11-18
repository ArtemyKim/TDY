package com.tdy.domain.chat.dto;

/**
 * POST /chat/messages/{id}/like 응답, 그리고 /topic/chat/likes 브로드캐스트 본문 (API.md §12).
 * liked 는 요청한 사람이 이 글에 👍 을 눌렀는지 (브로드캐스트에서는 항상 false).
 */
public record ChatLikeResult(Long id, int likeCount, boolean liked) {
}
