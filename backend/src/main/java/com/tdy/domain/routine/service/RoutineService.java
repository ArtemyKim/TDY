package com.tdy.domain.routine.service;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.tdy.domain.bus.dto.Arrival;
import com.tdy.domain.incident.model.IncidentImpact;
import com.tdy.domain.incident.service.IncidentService;
import com.tdy.domain.routine.dto.BoardingDtos.BoardingResponse;
import com.tdy.domain.routine.dto.RoutinePlace;
import com.tdy.domain.routine.dto.Routine;
import com.tdy.domain.routine.dto.RoutineCandidate;
import com.tdy.domain.routine.dto.RoutineCandidate.RouteOption;
import com.tdy.domain.routine.dto.RoutineDaily;
import com.tdy.domain.routine.dto.RoutineInput;
import com.tdy.domain.routine.dto.RoutineInput.ItineraryChoice;
import com.tdy.domain.routine.dto.RoutineItinerary;
import com.tdy.domain.routine.dto.RoutinePreview;
import com.tdy.domain.routine.dto.RoutineStatus;
import com.tdy.domain.routine.mapper.RoutineMapper;
import com.tdy.domain.routine.service.RoutineTargetResolver.ItineraryEstimate;
import com.tdy.domain.routine.service.RoutineTargetResolver.RouteEstimate;
import com.tdy.domain.routine.service.RoutineTargetResolver.RoutineTarget;
import com.tdy.domain.transit.dto.Itinerary;
import com.tdy.domain.transit.dto.Leg;
import com.tdy.domain.transit.dto.LegRoute;
import com.tdy.domain.transit.dto.TransitResponse;
import com.tdy.domain.transit.service.TransitService;
import com.tdy.domain.transit.service.DelayCalculator;
import com.tdy.global.common.TimeUtil;
import com.tdy.global.config.TdyProperties;
import com.tdy.global.exception.BusinessException;
import com.tdy.global.exception.ErrorCode;

/**
 * 루틴 CRUD + 후보 경로 조회 + 오늘 상태(phase/candidates) + 수동 대상 변경·출발·탑승 결과 처리 (FR-06, FR-07, API.md §9).
 * 루틴 = 출발 장소 → 도착 장소 + 선택한 경로(카카오 경로 스냅샷) 여러 개. 대상 결정은 RoutineTargetResolver, 오늘의 상태는 routine_daily.
 * 외부 경로 API 는 candidates() 에서만 부르고, 저장된 루틴은 스냅샷만 쓴다 (매일 호출 없음).
 */
@Service
public class RoutineService {

    private static final Logger log = LoggerFactory.getLogger(RoutineService.class);
    /** 탑승 확인 이후 이만큼 지나면 DONE */
    private static final int DONE_AFTER_MIN = 30;
    /** 도착 몇 분 전부터 ARRIVING */
    private static final int ARRIVING_MIN = 5;
    private static final TypeReference<Map<String, List<String>>> SELECTED_TYPE = new TypeReference<>() {};

    private final RoutineMapper routineMapper;
    private final RoutineTargetResolver resolver;
    private final IncidentService incidentService;
    private final TransitService transitService;
    private final ObjectMapper om;
    private final TdyProperties props;

    public RoutineService(RoutineMapper routineMapper, RoutineTargetResolver resolver, IncidentService incidentService,
                          TransitService transitService, ObjectMapper om, TdyProperties props) {
        this.props = props;
        this.routineMapper = routineMapper;
        this.resolver = resolver;
        this.incidentService = incidentService;
        this.transitService = transitService;
        this.om = om;
    }

    // ---------- 후보 경로 (등록 화면 2단계) ----------

    /** 출발 장소 → 도착 장소의 경로 목록 (버스 시작 먼저). 여기서만 카카오를 호출한다 */
    public TransitResponse candidates(RoutinePlace from, RoutinePlace to) {
        return transitService.search(from.lat(), from.lng(), from.name(), to.lat(), to.lng(), to.name(), null);
    }

    // ---------- CRUD ----------

    public List<Routine> list(long userId) {
        List<Routine> list = routineMapper.findByUser(userId);
        list.forEach(this::decorate);
        return list;
    }

    public Routine get(long userId, long id) {
        Routine r = routineMapper.findById(id);
        if (r == null) throw new BusinessException(ErrorCode.ROUTINE_NOT_FOUND);
        if (!r.getUserId().equals(userId)) throw new BusinessException(ErrorCode.FORBIDDEN);
        decorate(r);
        return r;
    }

    /** 스케줄러용 (소유자 검사 없음) */
    public Routine load(long id) {
        Routine r = routineMapper.findById(id);
        if (r != null) decorate(r);
        return r;
    }

    @Transactional
    public Routine create(long userId, RoutineInput in) {
        validate(in);
        Routine r = new Routine();
        r.setUserId(userId);
        in.applyTo(r);
        routineMapper.insert(r);
        saveItineraries(r.getId(), in.itineraries());
        return get(userId, r.getId());
    }

    /**
     * 루틴 수정. 알림 시각에 영향을 주는 값(탑승 시각·요일·알림 몇 분 전·도보 보정·경로)이 바뀌면 오늘의 발송 기록을 지운다 —
     * 안 지우면 "오늘 이미 보냄" 으로 남아, 시각을 바꿔도 그날은 알림이 다시 울리지 않는다.
     */
    @Transactional
    public Routine update(long userId, long id, RoutineInput in) {
        Routine r = get(userId, id);
        String before = alarmSignature(r);
        validate(in);
        in.applyTo(r);
        routineMapper.update(r);
        saveItineraries(id, in.itineraries());
        Routine saved = get(userId, id);
        if (!before.equals(alarmSignature(saved))) {
            routineMapper.resetDailyAlarms(id, TimeUtil.today());
            saved.setDepartSentAt(null);
        }
        return saved;
    }

    /** 알림 시각을 결정하는 값들을 한 줄로 (수정 전후 비교용). alarmTime 은 경로·시간표까지 반영한 계산값 */
    private static String alarmSignature(Routine r) {
        return r.getBoardTime() + "|" + r.getDaysCsv() + "|" + r.getNotifyMin() + "|" + r.getWalkAdjustMin() + "|" + r.getAlarmTime();
    }

    @Transactional
    public Routine setEnabled(long userId, long id, boolean enabled) {
        get(userId, id);
        routineMapper.updateEnabled(id, enabled);
        return get(userId, id);
    }

    /** 지도 메인에 항상 표시 on/off */
    @Transactional
    public Routine setShowOnMap(long userId, long id, boolean on) {
        get(userId, id);
        routineMapper.updateShowOnMap(id, on);
        return get(userId, id);
    }

    @Transactional
    public void delete(long userId, long id) {
        if (routineMapper.delete(id, userId) == 0) throw new BusinessException(ErrorCode.ROUTINE_NOT_FOUND);
    }

    /** 시각 형식, 경로마다 대중교통 구간이 있는지, 첫 구간이 버스면 매칭된(탈 수 있는) 노선이 있는지 */
    private void validate(RoutineInput in) {
        if (TimeUtil.parseHHmm(in.boardTime()) == null) throw new BusinessException(ErrorCode.VALIDATION_ERROR, "boardTime 형식은 HH:mm 입니다.");
        for (ItineraryChoice c : in.itineraries()) {
            Itinerary it = c.itinerary();
            if (it == null || it.legs() == null || it.firstTransitLeg() == null) {
                throw new BusinessException(ErrorCode.VALIDATION_ERROR, "대중교통 구간이 없는 경로는 루틴에 넣을 수 없습니다.");
            }
            Leg first = it.firstTransitLeg();
            if (first.isBus() && first.routes().stream().noneMatch(LegRoute::isMatched)) {
                throw new BusinessException(ErrorCode.ROUTINE_NO_ROUTE, "첫 버스 구간의 노선을 우리 데이터에서 찾지 못해 알림을 계산할 수 없습니다.");
            }
        }
    }

    /** 선택 경로를 스냅샷 행으로 저장 (기존 행은 모두 지우고 다시) */
    private void saveItineraries(long routineId, List<ItineraryChoice> choices) {
        routineMapper.deleteItineraries(routineId);
        int p = 0;
        for (ItineraryChoice c : choices) {
            RoutineItinerary row = toRow(c, p++);
            row.setRoutineId(routineId);
            routineMapper.insertItinerary(row);
        }
    }

    /** ItineraryChoice → routine_itineraries 행 (JSON 직렬화 포함). preview 도 같은 변환을 쓴다 */
    RoutineItinerary toRow(ItineraryChoice c, int priority) {
        Itinerary it = c.itinerary();
        RoutineItinerary row = new RoutineItinerary();
        row.setPriority(priority);
        row.setItinerary(it);
        row.setSelectedRouteIds(c.selectedRouteIds() == null ? Map.of() : c.selectedRouteIds());
        row.setFirstMode(Itinerary.firstModeOf(it.legs()));
        row.setSummary(it.summary());
        row.setTotalMin(it.totalMin());
        row.setTransfers(it.transfers());
        row.setFare(it.fare());
        Leg firstLeg = it.legs().get(0), lastLeg = it.legs().get(it.legs().size() - 1);
        row.setWalkToFirstMin(firstLeg.isWalk() ? firstLeg.min() : 0);
        row.setWalkFromLastMin(lastLeg.isWalk() ? lastLeg.min() : 0);
        Leg firstT = it.firstTransitLeg(), lastT = it.lastTransitLeg();
        row.setFirstStopId(firstT != null && firstT.from() != null ? firstT.from().stopId() : null);
        if (lastT != null && lastT.to() != null) {
            row.setLastStopId(lastT.to().stopId());
            row.setLastLat(lastT.to().lat());
            row.setLastLng(lastT.to().lng());
        }
        try {
            row.setItineraryJson(om.writeValueAsString(it));
            row.setSelectedJson(om.writeValueAsString(row.getSelectedRouteIds()));
        } catch (Exception e) {
            throw new BusinessException(ErrorCode.VALIDATION_ERROR, "경로를 저장할 수 없는 형식입니다.");
        }
        return row;
    }

    /** itineraries(스냅샷 JSON → 객체) 와 alarmTime(시간표 기준 — 탑승 30분 전부터는 도착정보로 다시 정해진다) 채우기 */
    public void decorate(Routine r) {
        loadItineraries(r);
        RoutineTarget t = resolver.resolve(r, null, null, false);
        if (t != null) r.setAlarmTime(t.alarmAt().toLocalTime().format(TimeUtil.HHMM));
        if (r.getId() != null) { // 오늘 출발 알림을 이미 보냈는지 (앱 안 알림용)
            RoutineDaily d = routineMapper.findDaily(r.getId(), TimeUtil.today());
            r.setDepartSentAt(d == null ? null : TimeUtil.iso(d.getDepartSentAt()));
        }
        try {
            List<IncidentImpact> all = todayImpacts(r);
            r.setIncidents(incidentsOf(r, all)); // 목록 카드 "이 루틴에 이례상황 있음" (실패해도 루틴 목록은 떠야 한다)
            setDelays(r, all);                   // 목록 카드 "40분 + 5분"
        } catch (Exception e) {
            log.debug("[루틴] 이례상황 조회 실패 (무시): {}", e.toString());
        }
    }

    void loadItineraries(Routine r) {
        List<RoutineItinerary> rows = routineMapper.findItineraries(r.getId());
        for (RoutineItinerary row : rows) {
            try {
                row.setItinerary(om.readValue(row.getItineraryJson(), Itinerary.class));
                row.setSelectedRouteIds(row.getSelectedJson() == null ? Map.of() : om.readValue(row.getSelectedJson(), SELECTED_TYPE));
            } catch (Exception e) {
                log.warn("루틴 {} 경로 스냅샷 파싱 실패: {}", r.getId(), e.toString());
            }
        }
        r.setItineraries(rows);
    }

    // ---------- 미리보기 ----------

    /** 등록 화면 "예상 알림": 시간표 기준 (도착정보 API 를 부르지 않는다). 저장하지 않는다 */
    public RoutinePreview preview(RoutineInput in) {
        validate(in);
        Routine r = new Routine();
        in.applyTo(r);
        List<RoutineItinerary> rows = new ArrayList<>();
        int i = 0;
        for (ItineraryChoice c : in.itineraries()) {
            RoutineItinerary row = toRow(c, i);
            row.setId((long) i++); // 임시 ID = 요청 순서 (응답 index 로 되돌려 준다)
            rows.add(row);
        }
        r.setItineraries(rows);
        RoutineTarget t = resolver.resolve(r, null, null, false);
        if (t == null) throw new BusinessException(ErrorCode.ROUTINE_NO_ROUTE, "알림을 계산할 수 있는 경로가 없습니다.");
        List<RoutinePreview.PerItinerary> per = new ArrayList<>();
        for (ItineraryEstimate e : t.estimates()) {
            RouteEstimate re = e.targetRoute();
            per.add(new RoutinePreview.PerItinerary(e.itineraryId().intValue(), e.itinerary().getFirstMode(), e.itinerary().getSummary(),
                    re == null ? null : re.routeId(), re == null ? e.itinerary().firstTransitLeg().line() : re.route().getNumber(),
                    TimeUtil.iso(e.arrival()), TimeUtil.iso(e.departBy())));
        }
        return new RoutinePreview(t.targetItineraryId().intValue(), t.targetRouteId(), TimeUtil.iso(t.targetArrival()),
                TimeUtil.iso(t.departBy()), TimeUtil.iso(t.alarmAt()), per);
    }

    // ---------- 오늘 상태 ----------

    @Transactional
    public RoutineDaily daily(long routineId, LocalDate date) {
        routineMapper.insertDailyIfAbsent(routineId, date);
        return routineMapper.findDaily(routineId, date);
    }

    /** 오늘의 대상 결정 (수동 변경 반영) — 스케줄러·상태 화면 공용 */
    public RoutineTarget resolveToday(Routine r, RoutineDaily d) {
        boolean ov = d != null && d.overridden();
        return resolver.resolve(r, ov ? d.getTargetItineraryId() : null, ov ? d.getTargetRouteId() : null, true);
    }

    public RoutineStatus status(long userId, long id) {
        return statusOf(get(userId, id));
    }

    public RoutineStatus statusOf(Routine r) {
        ZonedDateTime now = TimeUtil.now();
        LocalDate today = now.toLocalDate();
        RoutineDaily d = daily(r.getId(), today);
        RoutineTarget t = resolveToday(r, d);
        String phase = phaseOf(r, t, d, now);
        List<RoutineCandidate> candidates = t == null ? List.of() : candidatesOf(t);
        List<IncidentImpact> incidents = incidentsOf(r);
        // 실시간 구간에서 버스 도착을 못 얻었으면(NO_INFO · CALL_FAILED) busArrivalAt 을 비운다.
        // 그때의 알림·출발 시각은 희망 탑승 시각 기준이다 (그 시각에 "버스 도착 정보 없음" 으로 알린다)
        String info = t != null ? t.arrivalInfo() : null;
        boolean arrivalKnown = t != null && !"NO_INFO".equals(info) && !"CALL_FAILED".equals(info);
        return new RoutineStatus(r, today.toString(), phase,
                t != null ? t.targetItineraryId() : null, t != null ? t.targetRouteId() : null, t != null && t.overridden(), candidates,
                t != null ? TimeUtil.iso(t.alarmAt()) : null,
                t != null ? TimeUtil.iso(t.departBy()) : null,
                arrivalKnown ? TimeUtil.iso(t.targetArrival()) : null,
                incidents, TimeUtil.iso(t != null ? t.updatedAt() : now), t != null && t.stale(), info);
    }

    /**
     * 후보 목록: 선택 경로마다 하나, 그 안에 첫 버스 구간의 노선별 항목.
     * recommended = 대상 노선 예측좌석 ≤3 이고 다른 노선(어느 경로든)의 예측좌석 >3 일 때 가장 여유 있는 하나.
     */
    static List<RoutineCandidate> candidatesOf(RoutineTarget t) {
        RouteEstimate target = t.targetRoute();
        Integer targetSeat = target != null && target.live() != null ? target.live().predictedSeat() : null;
        boolean targetFull = targetSeat != null && targetSeat <= Arrival.WARN_SEAT;
        RouteEstimate recommended = null;
        if (targetFull) {
            Integer best = null;
            for (ItineraryEstimate ie : t.estimates()) {
                for (RouteEstimate e : ie.routes()) {
                    if (e == target || e.live() == null || e.live().predictedSeat() == null) continue;
                    int s = e.live().predictedSeat();
                    if (s > Arrival.WARN_SEAT && (best == null || s > best)) { best = s; recommended = e; }
                }
            }
        }
        List<RoutineCandidate> out = new ArrayList<>();
        for (ItineraryEstimate ie : t.estimates()) {
            boolean isTargetIt = ie.itineraryId() != null && ie.itineraryId().equals(t.targetItineraryId());
            boolean recIt = false;
            List<RouteOption> routes = new ArrayList<>();
            for (RouteEstimate e : ie.routes()) {
                boolean isTarget = isTargetIt && e.routeId().equals(t.targetRouteId());
                boolean rec = e == recommended;
                recIt |= rec;
                routes.add(new RouteOption(e.routeId(), e.route().getNumber(), e.route().getTypeGroup(), e.live(),
                        TimeUtil.iso(e.arrival()), isTarget, rec, reasonOf(e, rec, ie.basis())));
            }
            String reason = ie.targetRoute() != null ? reasonOf(ie.targetRoute(), recIt, ie.basis())
                    : ie.arrival().toLocalTime().format(TimeUtil.HHMM) + " 열차 · " + ie.basis();
            // 버스 도착을 모르는 경로는 도착 시각을 비운다 (ie.arrival 은 희망 탑승 시각이라 버스 도착이 아니다)
            boolean arrivalKnown = ie.targetRoute() == null || ie.targetRoute().arrival() != null;
            out.add(new RoutineCandidate(ie.itineraryId(), ie.itinerary().getFirstMode(), ie.itinerary().getSummary(), routes,
                    arrivalKnown ? TimeUtil.iso(ie.arrival()) : null, TimeUtil.iso(ie.departBy()), isTargetIt, recIt, reason));
        }
        return out;
    }

    /** "예측 2석 · 만석 임박" / "예측 18석 · 여유 있음" / "08:55 도착 예정 (배차 추정)" / 도착 정보가 없으면 그 사유 ("버스 도착 정보 없음" · "호출 실패") */
    static String reasonOf(RouteEstimate e, boolean recommended, String basis) {
        Arrival a = e.live();
        if (a != null) {
            if (a.predictedSeat() != null) {
                String level = a.predictedSeat() <= Arrival.WARN_SEAT ? "만석 임박" : a.predictedSeat() <= 10 ? "여유 적음" : "여유 있음";
                return "예측 " + a.predictedSeat() + "석 · " + level + (recommended ? " · 추천" : "");
            }
            if (a.congestion() != null) return "혼잡도 " + a.congestion();
            int min = Math.max(0, a.arrivalSec() == null ? 0 : a.arrivalSec() / 60);
            return min == 0 ? "곧 도착" : min + "분 후 도착";
        }
        if (e.fromSeq() == null) return "승차 정류장 순번을 모르는 노선";
        if (e.arrival() == null) return basis;
        return e.arrival().toLocalTime().format(TimeUtil.HHMM) + " 도착 예정 (배차 추정)";
    }

    /**
     * phase: DONE > BOARDING_CHECK > ARRIVING > DEPARTED > ALARM_SENT > WIDGET > IDLE
     *  - IDLE: 오늘 요일이 아니거나 꺼짐, 또는 widgetStartTime 전
     *  - WIDGET: widgetStartTime 이후 (없으면 알람 30분 전)
     *  - ALARM_SENT: 출발 푸시를 보냈거나 alarmAt 이 지남
     *  - DEPARTED: 사용자가 "출발했어요"
     *  - ARRIVING: 대상 도착 5분 전부터
     *  - BOARDING_CHECK: 대상 도착 시각 이후 (탑승 확인 푸시)
     *  - DONE: 탑승 결과 기록 또는 도착 + 30분
     */
    static String phaseOf(Routine r, RoutineTarget t, RoutineDaily d, ZonedDateTime now) {
        boolean runsToday = Boolean.TRUE.equals(r.getEnabled()) && r.runsOn(TimeUtil.dayCode(now.getDayOfWeek()));
        if (!runsToday || t == null) return "IDLE";
        if (d != null && d.getBoardingResult() != null) return "DONE";
        if (now.isAfter(t.targetArrival().plusMinutes(DONE_AFTER_MIN))) return "DONE";
        boolean checkSent = d != null && d.getBoardingCheckSentAt() != null;
        if (checkSent || !now.isBefore(t.targetArrival())) return "BOARDING_CHECK";
        if (!now.isBefore(t.targetArrival().minusMinutes(ARRIVING_MIN))) return "ARRIVING";
        if (d != null && d.getDepartedAt() != null) return "DEPARTED";
        boolean departSent = d != null && d.getDepartSentAt() != null;
        if (departSent || !now.isBefore(t.alarmAt())) return "ALARM_SENT";
        ZonedDateTime widgetStart = TimeUtil.todayAt(r.getWidgetStartTime());
        if (widgetStart == null) widgetStart = t.alarmAt().minusMinutes(30);
        if (!now.isBefore(widgetStart)) return "WIDGET";
        return "IDLE";
    }

    /** 이동 시간대 앞뒤로 두는 여유(분) — 이례상황 시각이 근사치이고 버스도 늦을 수 있어서 */
    static final int INCIDENT_MARGIN_MIN = 10;

    /**
     * 루틴의 이동 시간대 [출발, 도착] 에 앞뒤 여유를 붙인 것. 출발 = 희망 탑승 시각 − 첫 도보, 도착 = 출발 + 전체 소요 시간.
     * (예: 09:00 탑승 · 첫 도보 10분 · 총 90분 → 08:50~10:20 → 여유 10분씩 08:40~10:30)
     * 환승 대기 등으로 실제와 조금 다를 수 있다. 탑승 시각이나 소요 시간을 모르면 null (시간대로 거르지 않는다).
     */
    public static ZonedDateTime[] tripWindow(String boardTime, Integer walkToFirstMin, Integer totalMin, LocalDate date) {
        LocalTime board = TimeUtil.parseHHmm(boardTime);
        if (board == null || totalMin == null) return null;
        ZonedDateTime depart = ZonedDateTime.of(date, board, TimeUtil.SEOUL).minusMinutes(walkToFirstMin == null ? 0 : walkToFirstMin);
        return new ZonedDateTime[] { depart.minusMinutes(INCIDENT_MARGIN_MIN), depart.plusMinutes(totalMin + INCIDENT_MARGIN_MIN) };
    }

    /**
     * 선택 경로의 버스 구간 노선에 걸린 오늘 이례상황 중, 그 구간의 승차→하차 순번과 겹치고 이동 시간대(tripWindow)와도 겹치는 것.
     * 오늘이 루틴 요일이 아니면 없다 — 예전엔 시각·요일을 안 봐서 9시 루틴에 15~18시 공사가, 평일 루틴에 주말 집회가 떴다.
     */
    public List<IncidentImpact> incidentsOf(Routine r) {
        return incidentsOf(r, todayImpacts(r));
    }

    /** 오늘 이 루틴의 노선들에 걸린 영향 전부 (구간·시간대로 거르기 전). 오늘이 루틴 요일이 아니면 없다 */
    private List<IncidentImpact> todayImpacts(Routine r) {
        if (!r.runsOn(TimeUtil.dayCode(TimeUtil.today().getDayOfWeek()))) return List.of();
        return incidentService.impactsForRoutes(r.getRouteIds());
    }

    /**
     * 경로마다 오늘 이례상황 때문에 더 걸리는 시간(분)을 채운다 (DelayCalculator — 경로 검색과 같은 계산).
     * 출발 시각 = 희망 탑승 시각 − 첫 도보. 알림 시각은 당기지 않는다 (표시만).
     */
    private void setDelays(Routine r, List<IncidentImpact> all) {
        LocalTime board = TimeUtil.parseHHmm(r.getBoardTime());
        for (RoutineItinerary it : r.getItineraries()) {
            if (it.getItinerary() == null || board == null || all.isEmpty()) {
                it.setDelayMin(0);
                continue;
            }
            ZonedDateTime depart = ZonedDateTime.of(TimeUtil.today(), board, TimeUtil.SEOUL)
                    .minusMinutes(it.getWalkToFirstMin() == null ? 0 : it.getWalkToFirstMin());
            it.setDelayMin(DelayCalculator.delayMin(it.getItinerary(), all, depart, props.getIncident()::slowPct));
        }
    }

    private List<IncidentImpact> incidentsOf(Routine r, List<IncidentImpact> all) {
        LocalDate today = TimeUtil.today();
        List<IncidentImpact> out = new ArrayList<>();
        for (IncidentImpact i : all) {
            boolean hit = false;
            for (RoutineItinerary it : r.getItineraries()) {
                if (it.getItinerary() == null) continue;
                ZonedDateTime[] w = tripWindow(r.getBoardTime(), it.getWalkToFirstMin(), it.getTotalMin(), today);
                if (w != null && !i.overlapsTime(w[0], w[1])) continue;
                for (Leg l : it.getItinerary().legs()) {
                    for (LegRoute lr : l.routes()) {
                        if (!i.getRouteId().equals(lr.routeId())) continue;
                        if (lr.fromSeq() == null || lr.toSeq() == null || i.overlaps(lr.fromSeq(), lr.toSeq())) hit = true;
                    }
                }
            }
            if (hit) out.add(i);
        }
        return out;
    }

    // ---------- 오늘 상태 변경 ----------

    /** 오늘만 대상 경로(와 노선)를 바꾼다. 루틴에 선택된 경로여야 한다 */
    @Transactional
    public RoutineStatus overrideTarget(long userId, long id, Long itineraryId, String routeId) {
        Routine r = get(userId, id);
        RoutineItinerary it = r.itineraryById(itineraryId);
        if (it == null) throw new BusinessException(ErrorCode.VALIDATION_ERROR, "루틴에 선택된 경로가 아닙니다.");
        if (routeId != null && it.usableRoutes(it.firstTransitIdx()).stream().noneMatch(x -> routeId.equals(x.routeId()))) {
            throw new BusinessException(ErrorCode.VALIDATION_ERROR, "그 경로의 첫 버스 구간에서 탈 수 있는 노선이 아닙니다.");
        }
        RoutineDaily d = daily(id, TimeUtil.today());
        d.setTargetItineraryId(itineraryId);
        d.setTargetRouteId(routeId);
        d.setTargetOverridden(true);
        routineMapper.updateDaily(d);
        return statusOf(r);
    }

    /** "출발했어요" */
    @Transactional
    public RoutineStatus markDeparted(long userId, long id) {
        Routine r = get(userId, id);
        RoutineDaily d = daily(id, TimeUtil.today());
        if (d.getDepartedAt() == null) {
            d.setDepartedAt(OffsetDateTime.now());
            routineMapper.updateDaily(d);
        }
        return statusOf(r);
    }

    /** BOARDED/MISSED/SKIPPED 기록. MISSED + failoverTransit 이면 (현재 위치 또는 출발 장소) → 도착 장소 대안 경로 (FR-06). */
    @Transactional
    public BoardingResponse recordBoarding(long userId, long id, String result, Double lat, Double lng) {
        Routine r = get(userId, id);
        RoutineDaily d = daily(id, TimeUtil.today());
        RoutineTarget t = resolveToday(r, d);
        d.setBoardingResult(result);
        fillTarget(d, t, true);
        routineMapper.updateDaily(d);

        Itinerary alt = null;
        if ("MISSED".equals(result) && Boolean.TRUE.equals(r.getFailoverTransit()) && r.getTo() != null) {
            double sLat = lat != null ? lat : r.getFromLat();
            double sLng = lng != null ? lng : r.getFromLng();
            String sName = lat != null ? "현재 위치" : r.getFromName();
            try {
                alt = transitService.best(sLat, sLng, sName, r.getToLat(), r.getToLng(), r.getToName());
            } catch (Exception ignore) { /* 대안을 못 구해도 결과 기록은 성공 */ }
        }
        return new BoardingResponse(result, alt);
    }

    /** 스케줄러: 출발 푸시 발송 기록 (이미 보냈으면 false) */
    @Transactional
    public boolean markDepartSent(long routineId, RoutineTarget t) {
        RoutineDaily d = daily(routineId, TimeUtil.today());
        if (d.getDepartSentAt() != null) return false;
        d.setDepartSentAt(OffsetDateTime.now());
        fillTarget(d, t, false);
        routineMapper.updateDaily(d);
        return true;
    }

    /** 스케줄러: 탑승 확인 푸시 발송 기록 (이미 보냈으면 false) */
    @Transactional
    public boolean markBoardingCheckSent(long routineId, RoutineTarget t) {
        RoutineDaily d = daily(routineId, TimeUtil.today());
        if (d.getBoardingCheckSentAt() != null) return false;
        d.setBoardingCheckSentAt(OffsetDateTime.now());
        fillTarget(d, t, false);
        routineMapper.updateDaily(d);
        return true;
    }

    private static void fillTarget(RoutineDaily d, RoutineTarget t, boolean force) {
        if (t == null) return;
        if (force || !d.overridden()) {
            d.setTargetItineraryId(t.targetItineraryId());
            d.setTargetRouteId(t.targetRouteId());
        }
        d.setTargetArrivalAt(t.targetArrival().toOffsetDateTime());
        RouteEstimate e = t.targetRoute();
        if (e != null && e.live() != null) {
            d.setTargetVehicleId(e.live().vehicleId());
            d.setCurrentSeat(e.live().remainSeat());
            d.setPredictedSeat(e.live().predictedSeat());
        }
    }

    public List<Routine> allEnabled() {
        List<Routine> list = routineMapper.findAllEnabled();
        for (Routine r : list) loadItineraries(r); // 스케줄러가 직접 resolve 하므로 alarmTime 계산은 생략
        return list;
    }
}
