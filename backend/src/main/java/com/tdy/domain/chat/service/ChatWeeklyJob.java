package com.tdy.domain.chat.service;

import java.time.OffsetDateTime;
import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import com.tdy.domain.chat.dto.ChatTrust;
import com.tdy.domain.chat.mapper.ChatMapper;
import com.tdy.domain.notification.service.PushService;
import com.tdy.infra.push.PushPayload;

/**
 * 메신저 주간 배치 (규칙 문서 "주간 요약", "회복 방법") — 매주 월요일 09:00.
 * ① 지난 주에 제보한 사람에게 "지난 주 제보 n건 · n명에게 도움" 푸시
 * ② 패널티 없이 7일을 보낸 사람의 신뢰도 회복 (+3, 시작 점수까지)
 *
 * 월요일 아침에 보내므로 집계 대상은 **지난 주**다 (규칙 문서의 "이번 주" 를 발송 시점에 맞춰 적었다).
 */
@Component
public class ChatWeeklyJob {

    private static final Logger log = LoggerFactory.getLogger(ChatWeeklyJob.class);

    private final ChatMapper mapper;
    private final ChatTrustService trust;
    private final PushService push;

    public ChatWeeklyJob(ChatMapper mapper, ChatTrustService trust, PushService push) {
        this.mapper = mapper;
        this.trust = trust;
        this.push = push;
    }

    @Scheduled(cron = "0 0 9 * * MON", zone = "Asia/Seoul")
    public void run() {
        int sent = 0;
        try {
            List<ChatTrust> targets = mapper.findWeeklyTargets();
            OffsetDateTime since = OffsetDateTime.now().minusDays(7);
            for (ChatTrust t : targets) {
                if (t.getUserId() == null) continue;
                try {
                    int helped = mapper.countLikesReceived(t.getUserId(), since);
                    push.send(t.getUserId(), PushPayload.chatWeekly("지난 주 제보 요약",
                            "제보 " + t.getWeekPosts() + "건 · " + helped + "명에게 도움이 됐어요"));
                    sent++;
                } catch (Exception e) {
                    log.warn("[메신저] 주간 요약 발송 실패 (user {}): {}", t.getUserId(), e.toString());
                }
            }
            mapper.resetWeekPosts(ChatTrustService.weekStart());
            int recovered = trust.weeklyBonus();
            log.info("[메신저] 주간 요약 {}건 발송, 무패널티 회복 {}명", sent, recovered);
        } catch (Exception e) {
            log.warn("[메신저] 주간 배치 실패: {}", e.toString());
        }
    }
}
