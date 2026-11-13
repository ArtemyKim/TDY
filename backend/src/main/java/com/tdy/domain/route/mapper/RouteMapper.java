package com.tdy.domain.route.mapper;

import java.util.List;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import com.tdy.domain.route.dto.PathPoint;
import com.tdy.domain.route.dto.Route;
import com.tdy.domain.route.dto.RoutePathRow;
import com.tdy.domain.route.dto.RouteStop;
import com.tdy.domain.route.dto.RouteStopRow;

/**
 * routes / route_stops / route_paths 매퍼 (XML: mapper/RouteMapper.xml). FR-02, FR-03, FR-06(후보 노선), FR-11(영향 범위).
 */
@Mapper
public interface RouteMapper {
    Route findById(@Param("routeId") String routeId);
    /** 번호 정확 일치 우선, 부분 일치 포함 (최대 limit) */
    List<Route> findByNumber(@Param("number") String number, @Param("limit") int limit);
    /** 번호 정확 일치만 */
    List<Route> findByExactNumber(@Param("number") String number);
    List<Route> findAll();
    List<Route> findByIds(@Param("ids") List<String> ids);
    List<Route> findByStopId(@Param("stopId") String stopId);
    List<RouteStop> findStops(@Param("routeId") String routeId);
    RouteStop findStop(@Param("routeId") String routeId, @Param("stopId") String stopId);
    /** 종점(마지막 순번) 정류장 — 도착정보 대안 노선 판단용 */
    RouteStop findLastStop(@Param("routeId") String routeId);
    List<PathPoint> findPath(@Param("routeId") String routeId);
    /** 두 정류장을 모두 지나는 노선. ordered=true 면 from 순번 < to 순번인 것만 */
    List<Route> findThroughBoth(@Param("fromStopId") String fromStopId, @Param("toStopId") String toStopId,
                                @Param("ordered") boolean ordered);
    /** 사각형 범위 안에 정류장이 하나라도 있는 노선 ID (이례상황 영향 계산의 1차 필터) */
    List<String> findRouteIdsInBox(@Param("minLat") double minLat, @Param("maxLat") double maxLat,
                                   @Param("minLng") double minLng, @Param("maxLng") double maxLng);
    /** 노선에 등록된 정류장 수 (0 이면 아직 공공데이터 동기화 전) */
    int countStops(@Param("routeId") String routeId);
    int countAll();
    int countAllRouteStops();
    /** 정류장 순서가 없는 노선 (최대 limit 건) */
    List<Route> findWithoutStops(@Param("limit") int limit);

    // ---- 배치(RouteSyncJob) 용 ----
    int upsertRoute(Route route);
    int deleteRouteStops(@Param("routeId") String routeId);
    int insertRouteStop(RouteStopRow row);
    int deleteRoutePaths(@Param("routeId") String routeId);
    int insertRoutePath(RoutePathRow row);
}
