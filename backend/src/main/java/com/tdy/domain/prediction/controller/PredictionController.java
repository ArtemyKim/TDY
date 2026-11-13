package com.tdy.domain.prediction.controller;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.tdy.domain.prediction.dto.HourlyResponse;
import com.tdy.domain.prediction.dto.PredictionAbout;
import com.tdy.domain.prediction.dto.PredictionResponse;
import com.tdy.domain.prediction.service.PredictionService;

/**
 * 좌석 예측 API (API.md §4, FR-05)
 * GET /api/predictions?routeId&vehicleId&targetStopId, GET /api/predictions/hourly?routeId&stopId, GET /api/predictions/about
 */
@RestController
@RequestMapping("/api/predictions")
public class PredictionController {

    private final PredictionService predictionService;

    public PredictionController(PredictionService predictionService) {
        this.predictionService = predictionService;
    }

    @GetMapping
    public PredictionResponse predict(@RequestParam String routeId, @RequestParam String vehicleId,
                                      @RequestParam String targetStopId) {
        return predictionService.predict(routeId, vehicleId, targetStopId);
    }

    @GetMapping("/hourly")
    public HourlyResponse hourly(@RequestParam String routeId, @RequestParam String stopId) {
        return predictionService.hourly(routeId, stopId);
    }

    /** "예측은 어떻게 계산되나요" 화면용 정적 설명 */
    @GetMapping("/about")
    public PredictionAbout about() {
        return predictionService.about();
    }
}
