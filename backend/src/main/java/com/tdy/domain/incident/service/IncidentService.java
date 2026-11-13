package com.tdy.domain.incident.service;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;

import org.springframework.stereotype.Service;

import com.tdy.domain.incident.mapper.IncidentMapper;
import com.tdy.domain.incident.model.Geometry;
import com.tdy.domain.incident.model.Incident;
import com.tdy.domain.incident.model.IncidentImpact;
import com.tdy.domain.route.dto.PathPoint;
import com.tdy.global.common.GeoUtil;
import com.tdy.global.common.TimeUtil;
import com.tdy.global.exception.BusinessException;
import com.tdy.global.exception.ErrorCode;

/**
 * 이례상황 조회 서비스 (FR-11, API.md §8). 지도 표시·노선/루틴/경로의 영향 목록을 제공한다.
 */
@Service
public class IncidentService {

    private final IncidentMapper incidentMapper;

    public IncidentService(IncidentMapper incidentMapper) {
        this.incidentMapper = incidentMapper;
    }

    /** 날짜(기본 오늘)와 겹치는 이례상황. 좌표를 주면 범위 중심이 radius 안인 것만. */
    public List<Incident> list(LocalDate date, Double lat, Double lng, Integer radiusM) {
        return list(date, lat, lng, radiusM, false);
    }

    /** activeOnly=true 면 ends_at 이 지금보다 이전인 것(이미 끝난 것)은 제외 */
    public List<Incident> list(LocalDate date, Double lat, Double lng, Integer radiusM, boolean activeOnly) {
        OffsetDateTime now = OffsetDateTime.now();
        LocalDate d = date == null ? TimeUtil.today() : date;
        OffsetDateTime from = d.atStartOfDay(TimeUtil.SEOUL).toOffsetDateTime();
        OffsetDateTime to = d.plusDays(1).atStartOfDay(TimeUtil.SEOUL).toOffsetDateTime();
        List<Incident> list = incidentMapper.findOverlapping(from, to);
        List<Incident> out = new ArrayList<>();
        int r = radiusM == null ? 3000 : radiusM;
        for (Incident i : list) {
            if (activeOnly && i.endsAtTime() != null && i.endsAtTime().isBefore(now)) continue;
            if (lat != null && lng != null && !withinRadius(i.getGeometry(), lat, lng, r)) continue;
            i.setAffectedRouteIds(incidentMapper.findAffectedRouteIds(i.getId()));
            out.add(i);
        }
        return out;
    }

    /** 범위의 어느 점이든 중심에서 radius(+자체 반경) 안이면 포함 */
    private static boolean withinRadius(Geometry g, double lat, double lng, int radiusM) {
        double extra = g.getRadiusM() == null ? 0 : g.getRadiusM();
        for (PathPoint p : g.getPoints()) {
            if (GeoUtil.distanceM(lat, lng, p.getLat(), p.getLng()) <= radiusM + extra) return true;
        }
        return false;
    }

    public Incident get(long id) {
        Incident i = incidentMapper.findById(id);
        if (i == null) throw new BusinessException(ErrorCode.NOT_FOUND, "이례상황을 찾을 수 없습니다.");
        i.setAffectedRouteIds(incidentMapper.findAffectedRouteIds(id));
        return i;
    }

    public List<IncidentImpact> impactsOf(long incidentId) {
        return incidentMapper.findImpactsByIncident(incidentId);
    }

    /** 오늘(아직 안 끝난) 이 노선들에 걸린 영향 */
    public List<IncidentImpact> impactsForRoutes(List<String> routeIds) {
        if (routeIds == null || routeIds.isEmpty()) return List.of();
        OffsetDateTime now = OffsetDateTime.now();
        OffsetDateTime dayEnd = TimeUtil.today().plusDays(1).atStartOfDay(TimeUtil.SEOUL).toOffsetDateTime();
        return incidentMapper.findImpactsByRoutes(routeIds, now, dayEnd);
    }

    public List<IncidentImpact> impactsForRoute(String routeId) {
        return impactsForRoutes(List.of(routeId));
    }
}
