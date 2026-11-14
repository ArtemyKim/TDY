package com.tdy.domain.schedule.controller;

import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.tdy.domain.schedule.dto.Schedule;
import com.tdy.domain.schedule.dto.ScheduleInput;
import com.tdy.domain.schedule.service.ScheduleService;
import com.tdy.global.security.UserPrincipal;

import jakarta.validation.Valid;

/**
 * 스케줄러 일정 API 🔒 (API.md §11-1)
 * GET/POST /api/schedules, GET/PUT/DELETE /api/schedules/{id} — 모두 로그인 필요하고 내 일정만 보인다.
 */
@RestController
@RequestMapping("/api/schedules")
public class ScheduleController {

    private final ScheduleService scheduleService;

    public ScheduleController(ScheduleService scheduleService) {
        this.scheduleService = scheduleService;
    }

    @GetMapping
    public List<Schedule> list(@AuthenticationPrincipal UserPrincipal me) {
        return scheduleService.list(me.id());
    }

    @GetMapping("/{id}")
    public Schedule get(@AuthenticationPrincipal UserPrincipal me, @PathVariable long id) {
        return scheduleService.get(me.id(), id);
    }

    @PostMapping
    public ResponseEntity<Schedule> create(@AuthenticationPrincipal UserPrincipal me, @Valid @RequestBody ScheduleInput in) {
        return ResponseEntity.status(HttpStatus.CREATED).body(scheduleService.create(me.id(), in));
    }

    @PutMapping("/{id}")
    public Schedule update(@AuthenticationPrincipal UserPrincipal me, @PathVariable long id, @Valid @RequestBody ScheduleInput in) {
        return scheduleService.update(me.id(), id, in);
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> delete(@AuthenticationPrincipal UserPrincipal me, @PathVariable long id) {
        scheduleService.delete(me.id(), id);
        return ResponseEntity.noContent().build();
    }
}
