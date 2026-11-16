package com.tdy.domain.toilet.mapper;

import java.util.List;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import com.tdy.domain.toilet.dto.Toilet;

/**
 * toilets 매퍼 (XML: mapper/ToiletMapper.xml). 정류장 근처 화장실 지도 표시용.
 */
@Mapper
public interface ToiletMapper {
    /** 사각형 범위(위경도 min/max)로 1차 필터. 정확한 거리는 서비스에서 하버사인으로 계산 */
    List<Toilet> findInBox(@Param("minLat") double minLat, @Param("maxLat") double maxLat,
                           @Param("minLng") double minLng, @Param("maxLng") double maxLng);
}
