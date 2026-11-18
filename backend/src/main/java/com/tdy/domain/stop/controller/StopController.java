package com.tdy.domain.stop.controller;

import java.util.List;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.tdy.domain.stop.dto.Stop;
import com.tdy.domain.stop.dto.StopDetail;
import com.tdy.domain.stop.service.StopService;
import com.tdy.global.exception.BusinessException;
import com.tdy.global.exception.ErrorCode;

/**
 * 정류장 API (API.md §3, FR-01, FR-02, FR-03)
 * GET /api/stops?lat&lng&radius(기본 500) 거리순, GET /api/stops/{stopId} (+routes, +subway)
 * (/stops/{stopId}/arrivals 는 BusController, /stations 는 StationController)
 */
@RestController
@RequestMapping("/api/stops")
public class StopController {

    private final StopService stopService;

    public StopController(StopService stopService) {
        this.stopService = stopService;
    }

    @GetMapping
    public List<Stop> nearby(@RequestParam(required = false) Double lat,
                             @RequestParam(required = false) Double lng,
                             @RequestParam(required = false, defaultValue = "500") int radius,
                             @RequestParam(required = false) String q,
                             @RequestParam(required = false, defaultValue = "false") boolean withDirection) {
        if (q != null && !q.isBlank()) return stopService.searchByName(q, 20);
        if (lat == null || lng == null) throw new BusinessException(ErrorCode.VALIDATION_ERROR, "lat, lng 가 필요합니다.");
        List<Stop> list = stopService.nearby(lat, lng, Math.min(Math.max(radius, 50), 3000));
        // 방면은 쿼리가 하나 더 들어가므로 필요한 화면(익명 메신저)에서만 요청한다 — 지도 마커는 받지 않는다
        if (withDirection) stopService.fillDirections(list);
        return list;
    }

    @GetMapping("/{stopId}")
    public StopDetail detail(@PathVariable String stopId,
                             @RequestParam(defaultValue = "false") boolean withDirection) {
        return stopService.getDetail(stopId, withDirection);
    }
}
