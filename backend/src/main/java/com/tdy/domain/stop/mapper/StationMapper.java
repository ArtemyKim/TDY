package com.tdy.domain.stop.mapper;

import java.util.List;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import com.tdy.domain.stop.dto.Station;

/**
 * stations 매퍼 (XML: mapper/StationMapper.xml). FR-02, EI-10.
 */
@Mapper
public interface StationMapper {
    Station findById(@Param("stationId") String stationId);
    List<Station> findByName(@Param("q") String q, @Param("limit") int limit);
    List<Station> findInBox(@Param("minLat") double minLat, @Param("maxLat") double maxLat,
                            @Param("minLng") double minLng, @Param("maxLng") double maxLng);
    List<Station> findByLine(@Param("line") String line);
    int upsert(Station station);
}
