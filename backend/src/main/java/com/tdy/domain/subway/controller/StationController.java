package com.tdy.domain.subway.controller;

import java.util.List;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.tdy.domain.stop.dto.Station;
import com.tdy.domain.stop.dto.StationDetail;
import com.tdy.domain.stop.service.StopService;
import com.tdy.domain.subway.dto.StationArrivalsResponse;
import com.tdy.domain.subway.service.SubwayService;
import com.tdy.global.exception.BusinessException;
import com.tdy.global.exception.ErrorCode;

/**
 * 지하철역 API (API.md §6, FR-02, EI-09/EI-10)
 * GET /api/stations?q | ?lat&lng&radius(기본 1000), GET /api/stations/{id} (+nearbyStops 300m), GET /api/stations/{id}/arrivals
 */
@RestController
@RequestMapping("/api/stations")
public class StationController {

    /** 역 주변 정류장 반경 (API.md §6) */
    private static final int NEARBY_STOP_M = 300;

    private final StopService stopService;
    private final SubwayService subwayService;

    public StationController(StopService stopService, SubwayService subwayService) {
        this.stopService = stopService;
        this.subwayService = subwayService;
    }

    @GetMapping
    public List<Station> list(@RequestParam(required = false) String q,
                              @RequestParam(required = false) Double lat,
                              @RequestParam(required = false) Double lng,
                              @RequestParam(required = false, defaultValue = "1000") int radius) {
        if (q != null && !q.isBlank()) return stopService.searchStations(q, 20);
        if (lat == null || lng == null) throw new BusinessException(ErrorCode.VALIDATION_ERROR, "q 또는 lat, lng 가 필요합니다.");
        return stopService.nearbyStations(lat, lng, Math.min(Math.max(radius, 50), 5000));
    }

    @GetMapping("/{stationId}")
    public StationDetail detail(@PathVariable String stationId) {
        Station s = stopService.getStation(stationId);
        return StationDetail.of(s, stopService.nearby(s.getLat(), s.getLng(), NEARBY_STOP_M));
    }

    @GetMapping("/{stationId}/arrivals")
    public StationArrivalsResponse arrivals(@PathVariable String stationId) {
        return subwayService.arrivals(stationId);
    }
}
