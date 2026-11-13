package com.tdy.domain.route.controller;

import java.util.List;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.tdy.domain.incident.model.IncidentImpact;
import com.tdy.domain.incident.service.IncidentService;
import com.tdy.domain.route.dto.Route;
import com.tdy.domain.route.dto.RouteDetail;
import com.tdy.domain.route.dto.RoutePathResponse;
import com.tdy.domain.route.service.RouteService;
import com.tdy.domain.transit.dto.LegRoute;

/**
 * 노선 API (API.md §4, FR-02, FR-03, FR-06, FR-11)
 * GET /api/routes?number=, /api/routes/candidates?fromStopId&toStopId, /candidates/legs, /api/routes/{routeId}, /{routeId}/path, /{routeId}/incidents
 * (/{routeId}/buses 와 SSE 는 BusController)
 */
@RestController
@RequestMapping("/api/routes")
public class RouteController {

    private final RouteService routeService;
    private final IncidentService incidentService;

    public RouteController(RouteService routeService, IncidentService incidentService) {
        this.routeService = routeService;
        this.incidentService = incidentService;
    }

    @GetMapping
    public List<Route> search(@RequestParam(required = false) String number) {
        return routeService.searchByNumber(number);
    }

    /** /candidates 가 /{routeId} 보다 먼저 매칭되도록 리터럴 경로로 둔다 (Spring 은 리터럴을 우선한다) */
    @GetMapping("/candidates")
    public List<Route> candidates(@RequestParam String fromStopId, @RequestParam String toStopId) {
        return routeService.candidates(fromStopId, toStopId);
    }

    /** 경로 구간에 노선 추가 후보: 승차→하차 정류장을 순서대로 지나는 노선 (LegRoute, 순번 포함) */
    @GetMapping("/candidates/legs")
    public List<LegRoute> legCandidates(@RequestParam String fromStopId, @RequestParam String toStopId) {
        return routeService.legCandidates(fromStopId, toStopId);
    }

    @GetMapping("/{routeId}")
    public RouteDetail detail(@PathVariable String routeId) {
        return routeService.getDetail(routeId);
    }

    /** 노선 형상. fromStopId&toStopId 를 주면 그 구간만 (루틴 구간 표시) */
    @GetMapping("/{routeId}/path")
    public RoutePathResponse path(@PathVariable String routeId,
                                  @RequestParam(required = false) String fromStopId,
                                  @RequestParam(required = false) String toStopId) {
        return routeService.getPath(routeId, fromStopId, toStopId);
    }

    /** 오늘 이 노선에 걸린 이례상황 (FR-11) */
    @GetMapping("/{routeId}/incidents")
    public List<IncidentImpact> incidents(@PathVariable String routeId) {
        routeService.getRoute(routeId);
        return incidentService.impactsForRoute(routeId);
    }
}
