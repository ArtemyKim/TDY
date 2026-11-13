package com.tdy.domain.favorite.dto;

import java.util.List;

import com.tdy.domain.bus.dto.Arrival;
import com.tdy.domain.route.dto.Route;
import com.tdy.domain.stop.dto.Stop;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** 즐겨찾기 요청/응답 DTO (API.md §11). */
public final class FavoriteDtos {
    private FavoriteDtos() {}

    /** POST /favorites. STOP/ROUTE 는 targetId, PLACE 는 name+lat+lng(+address) */
    public record CreateRequest(@NotBlank @Pattern(regexp = "STOP|ROUTE|PLACE") String targetType,
                                @Size(max = 20) String targetId,
                                @Size(max = 100) String name,
                                @Size(max = 200) String address,
                                Double lat, Double lng) {}

    public record OrderRequest(@NotEmpty List<Long> ids) {}

    /** GET /favorites 응답: 세 그룹 */
    public record FavoritesResponse(List<FavStop> stops, List<FavRoute> routes, List<FavPlace> places) {}

    /** 정류장 즐겨찾기 + 바로 보이는 도착정보 (최대 3건) */
    public record FavStop(Long id, Stop stop, List<Arrival> arrivals) {}

    public record FavRoute(Long id, Route route) {}

    public record FavPlace(Long id, String name, String address, Double lat, Double lng) {}
}
