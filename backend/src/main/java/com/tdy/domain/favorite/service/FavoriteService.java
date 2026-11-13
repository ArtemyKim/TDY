package com.tdy.domain.favorite.service;

import java.util.ArrayList;
import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.tdy.domain.bus.dto.Arrival;
import com.tdy.domain.bus.service.BusService;
import com.tdy.domain.favorite.dto.Favorite;
import com.tdy.domain.favorite.dto.FavoriteDtos.CreateRequest;
import com.tdy.domain.favorite.dto.FavoriteDtos.FavPlace;
import com.tdy.domain.favorite.dto.FavoriteDtos.FavRoute;
import com.tdy.domain.favorite.dto.FavoriteDtos.FavStop;
import com.tdy.domain.favorite.dto.FavoriteDtos.FavoritesResponse;
import com.tdy.domain.favorite.mapper.FavoriteMapper;
import com.tdy.domain.route.dto.Route;
import com.tdy.domain.route.mapper.RouteMapper;
import com.tdy.domain.stop.dto.Stop;
import com.tdy.domain.stop.service.StopService;
import com.tdy.global.exception.BusinessException;
import com.tdy.global.exception.ErrorCode;

/**
 * 즐겨찾기 서비스 (FR-09, API.md §11). 정류장·노선·장소 세 그룹으로 나눠 돌려주고,
 * 정류장에는 도착정보 3건을 바로 붙인다 (실시간 조회 실패/비어 있음은 빈 목록으로 견딘다, NFR-02).
 */
@Service
public class FavoriteService {

    private static final Logger log = LoggerFactory.getLogger(FavoriteService.class);
    private static final int STOP_ARRIVALS = 3;

    private final FavoriteMapper favoriteMapper;
    private final RouteMapper routeMapper;
    private final StopService stopService;
    private final BusService busService;

    public FavoriteService(FavoriteMapper favoriteMapper, RouteMapper routeMapper, StopService stopService, BusService busService) {
        this.favoriteMapper = favoriteMapper;
        this.routeMapper = routeMapper;
        this.stopService = stopService;
        this.busService = busService;
    }

    public FavoritesResponse list(long userId) {
        List<FavStop> stops = new ArrayList<>();
        List<FavRoute> routes = new ArrayList<>();
        List<FavPlace> places = new ArrayList<>();
        for (Favorite f : favoriteMapper.findByUser(userId)) {
            switch (f.getTargetType()) {
                case "STOP" -> {
                    Stop s = safeStop(f.getTargetId());
                    if (s != null) stops.add(new FavStop(f.getId(), s, arrivalsOf(s.getStopId())));
                }
                case "ROUTE" -> {
                    Route r = routeMapper.findById(f.getTargetId());
                    if (r != null) routes.add(new FavRoute(f.getId(), r));
                }
                case "PLACE" -> places.add(new FavPlace(f.getId(), f.getName(), f.getAddress(), f.getLat(), f.getLng()));
                default -> { }
            }
        }
        return new FavoritesResponse(stops, routes, places);
    }

    private Stop safeStop(String stopId) {
        try {
            Stop s = stopService.getStop(stopId);
            stopService.fillRouteNumbers(List.of(s));
            return s;
        } catch (Exception e) {
            return null;
        }
    }

    /** 도착정보 최대 3건. 실시간 실패·빈 결과는 빈 목록 */
    private List<Arrival> arrivalsOf(String stopId) {
        try {
            List<Arrival> all = busService.getStopArrivals(stopId, "ALL").arrivals();
            return all.size() > STOP_ARRIVALS ? new ArrayList<>(all.subList(0, STOP_ARRIVALS)) : all;
        } catch (Exception e) {
            log.debug("즐겨찾기 정류장 도착정보 실패 stop={}: {}", stopId, e.toString());
            return List.of();
        }
    }

    @Transactional
    public Favorite create(long userId, CreateRequest req) {
        Favorite f = new Favorite();
        f.setUserId(userId);
        f.setTargetType(req.targetType());
        switch (req.targetType()) {
            case "ROUTE" -> {
                Route r = routeMapper.findById(nz(req.targetId()));
                if (r == null) throw new BusinessException(ErrorCode.ROUTE_NOT_FOUND);
                f.setTargetId(r.getRouteId());
                f.setName(r.getNumber());
            }
            case "STOP" -> {
                Stop s = stopService.getStop(nz(req.targetId()));
                f.setTargetId(s.getStopId());
                f.setName(s.getName());
                f.setLat(s.getLat());
                f.setLng(s.getLng());
            }
            case "PLACE" -> {
                if (req.name() == null || req.name().isBlank() || req.lat() == null || req.lng() == null) {
                    throw new BusinessException(ErrorCode.VALIDATION_ERROR, "PLACE 는 name, lat, lng 가 필요합니다.");
                }
                f.setName(req.name().trim());
                f.setAddress(req.address());
                f.setLat(req.lat());
                f.setLng(req.lng());
            }
            default -> throw new BusinessException(ErrorCode.VALIDATION_ERROR, "targetType 은 STOP|ROUTE|PLACE 입니다.");
        }
        if (f.getTargetId() != null && favoriteMapper.findByTarget(userId, f.getTargetType(), f.getTargetId()) != null) {
            throw new BusinessException(ErrorCode.DUPLICATE_FAVORITE);
        }
        Integer max = favoriteMapper.maxSortOrder(userId);
        f.setSortOrder(max == null ? 0 : max + 1);
        favoriteMapper.insert(f);
        return f;
    }

    private static String nz(String s) {
        if (s == null || s.isBlank()) throw new BusinessException(ErrorCode.VALIDATION_ERROR, "targetId 가 필요합니다.");
        return s;
    }

    @Transactional
    public void delete(long userId, long id) {
        if (favoriteMapper.delete(id, userId) == 0) throw new BusinessException(ErrorCode.FAVORITE_NOT_FOUND);
    }

    /** ids 순서대로 sortOrder 0,1,2... 를 다시 매긴다. 다른 사용자의 id 는 무시된다. */
    @Transactional
    public FavoritesResponse reorder(long userId, List<Long> ids) {
        int i = 0;
        for (Long id : ids) favoriteMapper.updateSortOrder(id, userId, i++);
        return list(userId);
    }
}
