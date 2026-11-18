package com.tdy.domain.toilet.controller;

import java.util.List;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.tdy.domain.toilet.dto.Toilet;
import com.tdy.domain.toilet.service.ToiletService;

/**
 * 정류장 근처 화장실 API (API.md §3-1). GET /api/toilets?lat&lng&radius(기본 500, 50~3000) 거리순, 최대 400개
 */
@RestController
@RequestMapping("/api/toilets")
public class ToiletController {

    private final ToiletService toiletService;

    public ToiletController(ToiletService toiletService) {
        this.toiletService = toiletService;
    }

    @GetMapping
    public List<Toilet> nearby(@RequestParam double lat,
                               @RequestParam double lng,
                               @RequestParam(required = false, defaultValue = "500") int radius) {
        return toiletService.nearby(lat, lng, Math.min(Math.max(radius, 50), 3000));
    }
}
