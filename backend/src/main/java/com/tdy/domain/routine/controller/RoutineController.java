package com.tdy.domain.routine.controller;

import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.tdy.domain.routine.dto.BoardingDtos.BoardingRequest;
import com.tdy.domain.routine.dto.BoardingDtos.BoardingResponse;
import com.tdy.domain.routine.dto.BoardingDtos.EnabledRequest;
import com.tdy.domain.routine.dto.BoardingDtos.TargetRequest;
import com.tdy.domain.routine.dto.RoutinePlace;
import com.tdy.domain.routine.dto.Routine;
import com.tdy.domain.routine.dto.RoutineInput;
import com.tdy.domain.routine.dto.RoutinePreview;
import com.tdy.domain.routine.dto.RoutineStatus;
import com.tdy.domain.routine.service.RoutineScheduler;
import com.tdy.domain.routine.service.RoutineService;
import com.tdy.infra.push.PushPayload;
import com.tdy.domain.transit.dto.TransitResponse;
import com.tdy.global.security.UserPrincipal;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;

/**
 * 루틴 API 🔒 (API.md §9, FR-06, FR-07)
 * GET/POST /api/routines, POST /api/routines/candidates, POST /api/routines/preview, PUT/DELETE /api/routines/{id}, PATCH /{id}/enabled,
 * GET /{id}/status, POST /{id}/target, POST /{id}/departed, POST /{id}/boarding
 */
@RestController
@RequestMapping("/api/routines")
public class RoutineController {

    private final RoutineService routineService;
    private final RoutineScheduler routineScheduler;

    public record ShowOnMapRequest(Boolean showOnMap) {}

    /** POST /routines/candidates 본문 */
    public record CandidatesRequest(@NotNull @Valid RoutinePlace from, @NotNull @Valid RoutinePlace to) {}

    public RoutineController(RoutineService routineService, RoutineScheduler routineScheduler) {
        this.routineService = routineService;
        this.routineScheduler = routineScheduler;
    }

    @GetMapping
    public List<Routine> list(@AuthenticationPrincipal UserPrincipal me) {
        return routineService.list(me.id());
    }

    @PostMapping
    public ResponseEntity<Routine> create(@AuthenticationPrincipal UserPrincipal me, @Valid @RequestBody RoutineInput in) {
        return ResponseEntity.status(HttpStatus.CREATED).body(routineService.create(me.id(), in));
    }

    /** 등록 화면 2단계: 출발 장소 → 도착 장소 후보 경로 (카카오 호출). /candidates 는 /{id} 보다 먼저 매칭된다 (리터럴 우선) */
    @PostMapping("/candidates")
    public TransitResponse candidates(@Valid @RequestBody CandidatesRequest req) {
        return routineService.candidates(req.from(), req.to());
    }

    /** 등록 화면 "예상 알림": 저장하지 않고 RoutineInput 그대로 계산 */
    @PostMapping("/preview")
    public RoutinePreview preview(@Valid @RequestBody RoutineInput in) {
        return routineService.preview(in);
    }

    @GetMapping("/{id}")
    public Routine get(@AuthenticationPrincipal UserPrincipal me, @PathVariable long id) {
        return routineService.get(me.id(), id);
    }

    @PutMapping("/{id}")
    public Routine update(@AuthenticationPrincipal UserPrincipal me, @PathVariable long id, @Valid @RequestBody RoutineInput in) {
        return routineService.update(me.id(), id, in);
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> delete(@AuthenticationPrincipal UserPrincipal me, @PathVariable long id) {
        routineService.delete(me.id(), id);
        return ResponseEntity.noContent().build();
    }

    @PatchMapping("/{id}/enabled")
    public Routine enabled(@AuthenticationPrincipal UserPrincipal me, @PathVariable long id, @RequestBody EnabledRequest req) {
        return routineService.setEnabled(me.id(), id, req.enabled() == null || req.enabled());
    }

    /** 지도 메인에 이 루틴 경로를 항상 표시할지 */
    @PatchMapping("/{id}/show-on-map")
    public Routine showOnMap(@AuthenticationPrincipal UserPrincipal me, @PathVariable long id, @RequestBody ShowOnMapRequest req) {
        return routineService.setShowOnMap(me.id(), id, req.showOnMap() == null || req.showOnMap());
    }

    @GetMapping("/{id}/status")
    public RoutineStatus status(@AuthenticationPrincipal UserPrincipal me, @PathVariable long id) {
        return routineService.status(me.id(), id);
    }

    /** 오늘만 대상 경로(및 노선)를 바꾼다 */
    @PostMapping("/{id}/target")
    public RoutineStatus target(@AuthenticationPrincipal UserPrincipal me, @PathVariable long id, @Valid @RequestBody TargetRequest req) {
        return routineService.overrideTarget(me.id(), id, req.itineraryId(), req.routeId());
    }

    /** 비상 알림: 이 루틴의 출발 알림을 지금 바로 보낸다 (푸시 + 응답으로 같은 내용을 돌려줘 화면에서도 울림) */
    @PostMapping("/{id}/alarm")
    public PushPayload alarmNow(@AuthenticationPrincipal UserPrincipal me, @PathVariable long id) {
        return routineScheduler.fireDepartNow(me.id(), id);
    }

    /** "출발했어요" */
    @PostMapping("/{id}/departed")
    public RoutineStatus departed(@AuthenticationPrincipal UserPrincipal me, @PathVariable long id) {
        return routineService.markDeparted(me.id(), id);
    }

    @PostMapping("/{id}/boarding")
    public BoardingResponse boarding(@AuthenticationPrincipal UserPrincipal me, @PathVariable long id,
                                     @Valid @RequestBody BoardingRequest req) {
        return routineService.recordBoarding(me.id(), id, req.result(), req.lat(), req.lng());
    }
}
