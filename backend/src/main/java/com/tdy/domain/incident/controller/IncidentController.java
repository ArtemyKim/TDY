package com.tdy.domain.incident.controller;

import java.time.LocalDate;
import java.util.List;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.tdy.domain.incident.model.Incident;
import com.tdy.domain.incident.model.IncidentImpact;
import com.tdy.domain.incident.service.IncidentService;

/**
 * 이례상황 API (API.md §8, FR-11)
 * GET /api/incidents?date=YYYY-MM-DD&lat&lng&radius, GET /api/incidents/{id} (+impacts)
 */
@RestController
@RequestMapping("/api/incidents")
public class IncidentController {

    private final IncidentService incidentService;

    public IncidentController(IncidentService incidentService) {
        this.incidentService = incidentService;
    }

    @GetMapping
    public List<Incident> list(@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
                               @RequestParam(required = false) Double lat,
                               @RequestParam(required = false) Double lng,
                               @RequestParam(required = false) Integer radius,
                               @RequestParam(required = false, defaultValue = "false") boolean active) {
        // active=true: 지금 시각 기준 이미 끝난(ends_at 지난) 이례상황은 뺀다 — 지도 메인용 (진행 중 + 오늘 예정만)
        return incidentService.list(date, lat, lng, radius, active);
    }

    /** Incident + { impacts: IncidentImpact[] } */
    @GetMapping("/{id}")
    public IncidentDetail detail(@PathVariable long id) {
        Incident i = incidentService.get(id);
        return new IncidentDetail(i, incidentService.impactsOf(id));
    }

    /** Incident 필드를 펼치고 impacts 를 덧붙인 응답 */
    public static class IncidentDetail extends Incident {
        private final List<IncidentImpact> impacts;

        IncidentDetail(Incident i, List<IncidentImpact> impacts) {
            setId(i.getId()); setKind(i.getKind()); setTitle(i.getTitle()); setPlaceText(i.getPlaceText());
            setStartsAt(i.startsAtTime()); setEndsAt(i.endsAtTime()); setSource(i.getSource()); setSourceRef(i.getSourceRef());
            setConfidence(i.getConfidence()); setGeomType(i.getGeomType()); setGeomJson(i.getGeomJson()); setRadiusM(i.getRadiusM());
            setDetourText(i.getDetourText()); setMarch(i.isMarch()); setControlLevel(i.getControlLevel());
            setAffectedRouteIds(i.getAffectedRouteIds());
            this.impacts = impacts;
        }

        public List<IncidentImpact> getImpacts() { return impacts; }
    }
}
