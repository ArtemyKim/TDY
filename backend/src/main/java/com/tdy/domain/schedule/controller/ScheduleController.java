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
import com.tdy.domain.schedule.service.ScheduleService;
import com.tdy.global.security.UserPrincipal;

/**
 * 스케줄러 일정 API 🔒 (API.md §9-1) — 계정별 저장
 * GET /api/schedules, POST /api/schedules, PUT /api/schedules/{id}, DELETE /api/schedules/{id}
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

    @PostMapping
    public ResponseEntity<Schedule> create(@AuthenticationPrincipal UserPrincipal me, @RequestBody Schedule body) {
        return ResponseEntity.status(HttpStatus.CREATED).body(scheduleService.create(me.id(), body));
    }

    @PutMapping("/{id}")
    public Schedule update(@AuthenticationPrincipal UserPrincipal me, @PathVariable long id, @RequestBody Schedule body) {
        return scheduleService.update(me.id(), id, body);
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> delete(@AuthenticationPrincipal UserPrincipal me, @PathVariable long id) {
        scheduleService.delete(me.id(), id);
        return ResponseEntity.noContent().build();
    }
}
