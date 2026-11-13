package com.tdy.domain.chat.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** 익명 메신저 정리 배치 (API.md §12): 매일 04:30, 24시간 지난 글과 지난 닉네임을 삭제한다. */
@Component
public class ChatCleanupJob {

    private static final Logger log = LoggerFactory.getLogger(ChatCleanupJob.class);

    private final ChatService chatService;

    public ChatCleanupJob(ChatService chatService) {
        this.chatService = chatService;
    }

    @Scheduled(cron = "0 30 4 * * *", zone = "Asia/Seoul")
    public void run() {
        try {
            int n = chatService.cleanup();
            log.info("[메신저] 오래된 글 {}건 삭제", n);
        } catch (Exception e) {
            log.warn("[메신저] 정리 실패: {}", e.toString());
        }
    }
}
