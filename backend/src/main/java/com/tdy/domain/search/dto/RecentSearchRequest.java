package com.tdy.domain.search.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** POST /recent-searches 요청 (API.md §2). targetId 는 PLACE 면 없음. */
public record RecentSearchRequest(@NotBlank @Pattern(regexp = "ROUTE|STOP|STATION|PLACE") String targetType,
                                  @Size(max = 20) String targetId,
                                  @NotBlank @Size(max = 100) String name,
                                  @Size(max = 200) String sub,
                                  Double lat, Double lng) {
}
