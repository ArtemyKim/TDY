package com.tdy.domain.schedule.service;

import java.time.LocalTime;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.tdy.domain.incident.service.IncidentService;
import com.tdy.domain.schedule.dto.Schedule;
import com.tdy.domain.schedule.mapper.ScheduleMapper;
import com.tdy.domain.transit.dto.Itinerary;
import com.tdy.domain.transit.dto.Leg;
import com.tdy.domain.transit.dto.LegRoute;
import com.tdy.domain.transit.service.DelayCalculator;
import com.tdy.global.common.TimeUtil;
import com.tdy.global.config.TdyProperties;
import com.tdy.global.exception.BusinessException;
import com.tdy.global.exception.ErrorCode;

/**
 * 스케줄러 일정 서비스 (API.md §9-1). 계정별 저장 — 예전 브라우저 저장(localStorage)을 대신한다.
 * 장소·경로는 프론트가 보낸 JSON 을 그대로 문자열로 보관하고, 읽을 때 다시 객체로 돌려준다.
 */
@Service
public class ScheduleService {

    private static final Pattern DATE = Pattern.compile("\\d{4}-\\d{2}-\\d{2}");
    private static final Pattern TIME = Pattern.compile("([01]\\d|2[0-3]):[0-5]\\d");

    private final ScheduleMapper mapper;
    private final ObjectMapper om;
    private final IncidentService incidentService;
    private final TdyProperties props;

    public ScheduleService(ScheduleMapper mapper, ObjectMapper om, IncidentService incidentService, TdyProperties props) {
        this.mapper = mapper;
        this.om = om;
        this.incidentService = incidentService;
        this.props = props;
    }

    public List<Schedule> list(long userId) {
        return mapper.findByUser(userId).stream().map(this::toApi).toList();
    }

    @Transactional
    public Schedule create(long userId, Schedule in) {
        Schedule s = toRow(in);
        s.setUserId(userId);
        mapper.insert(s);
        return get(userId, s.getId());
    }

    @Transactional
    public Schedule update(long userId, long id, Schedule in) {
        Schedule s = toRow(in);
        s.setId(id);
        s.setUserId(userId);
        if (mapper.update(s) == 0) throw new BusinessException(ErrorCode.SCHEDULE_NOT_FOUND);
        return get(userId, id);
    }

    @Transactional
    public void delete(long userId, long id) {
        if (mapper.delete(id, userId) == 0) throw new BusinessException(ErrorCode.SCHEDULE_NOT_FOUND);
    }

    private Schedule get(long userId, long id) {
        Schedule s = mapper.findById(id, userId);
        if (s == null) throw new BusinessException(ErrorCode.SCHEDULE_NOT_FOUND);
        return toApi(s);
    }

    /** 요청 → 저장할 행 (검증 + 기본값 + JSON 문자열화) */
    private Schedule toRow(Schedule in) {
        if (in.getDate() == null || !DATE.matcher(in.getDate()).matches()) throw bad("date 는 YYYY-MM-DD 입니다.");
        if (in.getTime() == null || !TIME.matcher(in.getTime()).matches()) throw bad("time 은 HH:mm 입니다.");
        String title = in.getTitle() == null ? "" : in.getTitle().trim();
        if (title.isEmpty()) throw bad("title 이 필요합니다.");
        Schedule s = new Schedule();
        s.setTitle(title.length() > 60 ? title.substring(0, 60) : title);
        s.setColor(in.getColor());
        s.setOn(in.getOn() == null || in.getOn());
        s.setDate(in.getDate());
        s.setTime(in.getTime());
        s.setFromJson(json(in.getFrom()));
        s.setToJson(json(in.getTo()));
        s.setItineraryJson(json(in.getItinerary()));
        s.setSource(in.getSource() == null || in.getSource().isBlank() ? null : in.getSource());
        s.setPre(in.getPre());
        s.setLead(in.getLead() == null ? 5 : Math.max(0, Math.min(120, in.getLead())));
        s.setSrc("google".equals(in.getSrc()) || "kakao".equals(in.getSrc()) ? in.getSrc() : "직접");
        s.setGcalId(cut(in.getGcalId(), 300));
        s.setGcalLoc(cut(in.getGcalLoc(), 500));
        s.setKcalId(cut(in.getKcalId(), 300));
        return s;
    }

    /** 행 → API 응답 (JSON 문자열을 객체로) */
    private Schedule toApi(Schedule s) {
        s.setFrom(node(s.getFromJson()));
        s.setTo(node(s.getToJson()));
        s.setItinerary(node(s.getItineraryJson()));
        s.setDelayMin(delayOf(s));
        return s;
    }

    /**
     * 오늘 일정이고 경로를 골라 뒀으면: 이례상황 때문에 더 걸리는 시간(분) — 목록의 "40분 + 5분" (DelayCalculator, 경로 검색과 같은 계산).
     * 그 밖은 0 (이례상황은 오늘 것만 알고 있다). 계산에 실패해도 일정 목록은 떠야 하므로 0.
     */
    private int delayOf(Schedule s) {
        try {
            if (s.getItinerary() == null || !TimeUtil.today().toString().equals(s.getDate())) return 0;
            LocalTime time = TimeUtil.parseHHmm(s.getTime());
            if (time == null) return 0;
            Itinerary it = om.treeToValue(s.getItinerary(), Itinerary.class);
            Set<String> routeIds = new LinkedHashSet<>();
            for (Leg l : it.legs()) for (LegRoute r : l.routes()) if (r.routeId() != null) routeIds.add(r.routeId());
            if (routeIds.isEmpty()) return 0;
            return DelayCalculator.delayMin(it, incidentService.impactsForRoutes(new ArrayList<>(routeIds)),
                    ZonedDateTime.of(TimeUtil.today(), time, TimeUtil.SEOUL), props.getIncident()::slowPct);
        } catch (Exception e) {
            return 0;
        }
    }

    private String json(JsonNode n) {
        if (n == null || n.isNull() || n.isMissingNode()) return null;
        try {
            return om.writeValueAsString(n);
        } catch (Exception e) {
            throw bad("장소·경로 JSON 을 읽지 못했습니다.");
        }
    }

    private JsonNode node(String s) {
        if (s == null || s.isBlank()) return null;
        try {
            return om.readTree(s);
        } catch (Exception e) {
            return null;
        }
    }

    private static String cut(String s, int max) {
        if (s == null || s.isBlank()) return null;
        return s.length() > max ? s.substring(0, max) : s;
    }

    private static BusinessException bad(String msg) {
        return new BusinessException(ErrorCode.VALIDATION_ERROR, msg);
    }
}
