package com.tdy.domain.subway.controller;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.tdy.domain.subway.dto.SubwayPositionsResponse;
import com.tdy.domain.subway.service.SubwayService;

/**
 * 지하철 열차 위치 API (FR-02 "지하철도 버스처럼 차량별 위치"). API.md 에는 없는 보조 엔드포인트.
 * GET /api/subway/positions?line=5호선
 */
@RestController
public class SubwayController {

    private final SubwayService subwayService;

    public SubwayController(SubwayService subwayService) {
        this.subwayService = subwayService;
    }

    @GetMapping("/api/subway/positions")
    public SubwayPositionsResponse positions(@RequestParam String line) {
        return subwayService.positions(line);
    }
}
