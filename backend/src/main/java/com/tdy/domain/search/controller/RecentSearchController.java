package com.tdy.domain.search.controller;

import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.tdy.domain.search.dto.RecentSearch;
import com.tdy.domain.search.dto.RecentSearchRequest;
import com.tdy.domain.search.service.RecentSearchService;
import com.tdy.global.security.UserPrincipal;

import jakarta.validation.Valid;

/**
 * 최근 검색 API 🔒 (API.md §2, FR-10)
 * GET/POST /api/recent-searches, DELETE /api/recent-searches/{id}, DELETE /api/recent-searches (전체)
 */
@RestController
@RequestMapping("/api/recent-searches")
public class RecentSearchController {

    private final RecentSearchService service;

    public RecentSearchController(RecentSearchService service) {
        this.service = service;
    }

    @GetMapping
    public List<RecentSearch> list(@AuthenticationPrincipal UserPrincipal me) {
        return service.list(me.id());
    }

    @PostMapping
    public ResponseEntity<Void> add(@AuthenticationPrincipal UserPrincipal me, @Valid @RequestBody RecentSearchRequest req) {
        service.add(me.id(), req);
        return ResponseEntity.status(HttpStatus.CREATED).build();
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> delete(@AuthenticationPrincipal UserPrincipal me, @PathVariable long id) {
        service.delete(me.id(), id);
        return ResponseEntity.noContent().build();
    }

    @DeleteMapping
    public ResponseEntity<Void> deleteAll(@AuthenticationPrincipal UserPrincipal me) {
        service.deleteAll(me.id());
        return ResponseEntity.noContent().build();
    }
}
