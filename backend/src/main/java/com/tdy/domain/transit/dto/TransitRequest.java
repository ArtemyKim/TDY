package com.tdy.domain.transit.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;

/** POST /transit/routes 요청 본문 (API.md §7): { start:{lat,lng,name}, end:{lat,lng,name}, departAt? } */
public record TransitRequest(@NotNull @Valid Point start, @NotNull @Valid Point end, String departAt) {

    public record Point(@NotNull Double lat, @NotNull Double lng, String name) {}
}
