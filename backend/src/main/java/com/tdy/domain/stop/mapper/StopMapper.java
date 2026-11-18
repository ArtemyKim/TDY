package com.tdy.domain.stop.mapper;

import java.util.List;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import com.tdy.domain.stop.dto.Stop;
import com.tdy.domain.stop.dto.StopDirection;
import com.tdy.domain.stop.dto.StopRouteNumber;

/**
 * stops 매퍼 (XML: mapper/StopMapper.xml). FR-01, FR-02, FR-03.
 */
@Mapper
public interface StopMapper {
    Stop findById(@Param("stopId") String stopId);
    List<Stop> findByName(@Param("q") String q, @Param("limit") int limit);
    int countAll();
    /** 사각형 범위(위경도 min/max)로 1차 필터. 정확한 거리는 서비스에서 하버사인으로 계산 */
    List<Stop> findInBox(@Param("minLat") double minLat, @Param("maxLat") double maxLat,
                         @Param("minLng") double minLng, @Param("maxLng") double maxLng);
    /** 정류장들을 지나는 노선 번호 (stop_id, number) — 번호순. 서비스에서 정류장당 6개로 자른다 */
    List<StopRouteNumber> findRouteNumbersByStops(@Param("stopIds") List<String> stopIds);
    /** 정류장들의 방면 (stop_id, direction) — 다음 정류장 이름 중 가장 많이 나오는 것. 종점 등 다음 정류장이 없으면 행이 없다 */
    List<StopDirection> findDirectionsByStops(@Param("stopIds") List<String> stopIds);
    int upsert(Stop stop);
}
