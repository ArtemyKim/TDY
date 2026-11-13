package com.tdy.domain.bus.controller;

import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import com.tdy.domain.bus.dto.RouteBusesResponse;
import com.tdy.domain.bus.dto.StopArrivalsResponse;
import com.tdy.domain.bus.service.BusService;
import com.tdy.domain.bus.service.SseHub;

/**
 * 실시간 버스 API (API.md §3·§4, FR-01, FR-04, NFR-01)
 * GET /api/routes/{routeId}/buses, GET /api/stops/{stopId}/arrivals?type=ALL|EXPRESS|LOCAL, GET /api/stream/routes/{routeId} (SSE)
 */
@RestController
@RequestMapping("/api")
public class BusController {

    private final BusService busService;
    private final SseHub sseHub;

    public BusController(BusService busService, SseHub sseHub) {
        this.busService = busService;
        this.sseHub = sseHub;
    }

    @GetMapping("/routes/{routeId}/buses")
    public RouteBusesResponse buses(@PathVariable String routeId) {
        return busService.getRouteBuses(routeId);
    }

    @GetMapping("/stops/{stopId}/arrivals")
    public StopArrivalsResponse arrivals(@PathVariable String stopId,
                                         @RequestParam(required = false, defaultValue = "ALL") String type) {
        return busService.getStopArrivals(stopId, type);
    }

    /** SSE 구독. 연결 직후 현재 캐시 값을 한 번 보내고, 이후 폴링(30초)마다 `buses` 이벤트를 받는다. */
    @GetMapping(value = "/stream/routes/{routeId}", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter stream(@PathVariable String routeId) {
        RouteBusesResponse first = busService.getRouteBuses(routeId);
        SseEmitter emitter = sseHub.subscribe(routeId);
        try {
            emitter.send(SseEmitter.event().name("buses").data(first));
        } catch (Exception ignore) {
            // 첫 전송 실패는 무시 (다음 폴링에서 재전송)
        }
        return emitter;
    }
}
