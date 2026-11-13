package com.tdy.domain.bus.service;

import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/**
 * SSE 구독자 관리 (GET /api/stream/routes/{routeId}). 이벤트명 `buses`, 30초마다 폴링 결과를 밀어준다 (NFR-01).
 */
@Component
public class SseHub {

    private static final Logger log = LoggerFactory.getLogger(SseHub.class);
    private static final long TIMEOUT_MS = 30L * 60 * 1000; // 30분 후 브라우저가 자동 재연결

    private final Map<String, List<SseEmitter>> emitters = new ConcurrentHashMap<>();

    public SseEmitter subscribe(String routeId) {
        SseEmitter emitter = new SseEmitter(TIMEOUT_MS);
        List<SseEmitter> list = emitters.computeIfAbsent(routeId, k -> new CopyOnWriteArrayList<>());
        list.add(emitter);
        Runnable remove = () -> list.remove(emitter);
        emitter.onCompletion(remove);
        emitter.onTimeout(remove);
        emitter.onError(e -> remove.run());
        return emitter;
    }

    /** 노선 구독자 전원에게 `buses` 이벤트 전송. 끊긴 연결은 제거한다. */
    public void publish(String routeId, Object payload) {
        List<SseEmitter> list = emitters.get(routeId);
        if (list == null || list.isEmpty()) return;
        for (SseEmitter e : list) {
            try {
                e.send(SseEmitter.event().name("buses").data(payload));
            } catch (IOException | IllegalStateException ex) {
                list.remove(e);
                log.debug("SSE 전송 실패로 구독 제거 routeId={}", routeId);
            }
        }
    }

    public boolean hasSubscribers(String routeId) {
        List<SseEmitter> list = emitters.get(routeId);
        return list != null && !list.isEmpty();
    }

    /** 구독 중인 노선 ID 목록 (SSE 구독만으로도 노선을 활성으로 유지하기 위해) */
    public List<String> subscribedRouteIds() {
        return emitters.entrySet().stream().filter(e -> !e.getValue().isEmpty()).map(Map.Entry::getKey).toList();
    }
}
