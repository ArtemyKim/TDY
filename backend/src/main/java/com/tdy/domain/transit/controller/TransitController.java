package com.tdy.domain.transit.controller;

import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.tdy.domain.transit.dto.TransitRequest;
import com.tdy.domain.transit.dto.TransitResponse;
import com.tdy.domain.transit.service.TransitService;

import jakarta.validation.Valid;

/**
 * 대중교통 경로 API (API.md §6, FR-02): POST /api/transit/routes
 */
@RestController
@RequestMapping("/api/transit")
public class TransitController {

    private final TransitService transitService;

    public TransitController(TransitService transitService) {
        this.transitService = transitService;
    }

    @PostMapping("/routes")
    public TransitResponse routes(@Valid @RequestBody TransitRequest req) {
        return transitService.search(req);
    }
}
