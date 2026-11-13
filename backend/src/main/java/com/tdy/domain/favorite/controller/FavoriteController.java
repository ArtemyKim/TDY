package com.tdy.domain.favorite.controller;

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

import com.tdy.domain.favorite.dto.Favorite;
import com.tdy.domain.favorite.dto.FavoriteDtos.CreateRequest;
import com.tdy.domain.favorite.dto.FavoriteDtos.FavoritesResponse;
import com.tdy.domain.favorite.dto.FavoriteDtos.OrderRequest;
import com.tdy.domain.favorite.service.FavoriteService;
import com.tdy.global.security.UserPrincipal;

import jakarta.validation.Valid;

/**
 * 즐겨찾기 API 🔒 (API.md §11, FR-09)
 * GET /api/favorites (3그룹), POST /api/favorites, DELETE /api/favorites/{id}, PUT /api/favorites/order
 */
@RestController
@RequestMapping("/api/favorites")
public class FavoriteController {

    private final FavoriteService favoriteService;

    public FavoriteController(FavoriteService favoriteService) {
        this.favoriteService = favoriteService;
    }

    @GetMapping
    public FavoritesResponse list(@AuthenticationPrincipal UserPrincipal me) {
        return favoriteService.list(me.id());
    }

    @PostMapping
    public ResponseEntity<Favorite> create(@AuthenticationPrincipal UserPrincipal me, @Valid @RequestBody CreateRequest req) {
        return ResponseEntity.status(HttpStatus.CREATED).body(favoriteService.create(me.id(), req));
    }

    /** /order 가 /{id} 보다 먼저 매칭되도록 경로를 분리 */
    @PutMapping("/order")
    public FavoritesResponse reorder(@AuthenticationPrincipal UserPrincipal me, @Valid @RequestBody OrderRequest req) {
        return favoriteService.reorder(me.id(), req.ids());
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> delete(@AuthenticationPrincipal UserPrincipal me, @PathVariable long id) {
        favoriteService.delete(me.id(), id);
        return ResponseEntity.noContent().build();
    }
}
