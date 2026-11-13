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
                             @RequestParam(required = false) String q) {
        if (q != null && !q.isBlank()) return stopService.searchByName(q, 20);
        if (lat == null || lng == null) throw new BusinessException(ErrorCode.VALIDATION_ERROR, "lat, lng 가 필요합니다.");
        return stopService.nearby(lat, lng, Math.min(Math.max(radius, 50), 3000));
    }

    @GetMapping("/{stopId}")
    public StopDetail detail(@PathVariable String stopId) {
        return stopService.getDetail(stopId);
    }
}
