package com.tdy.domain.bus.mapper;

import java.util.List;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import com.tdy.domain.bus.dto.BusSnapshot;

/**
 * bus_snapshots 매퍼 (XML: mapper/BusSnapshotMapper.xml). 예측 학습용 이력 저장.
 */
@Mapper
public interface BusSnapshotMapper {
    int insertAll(@Param("list") List<BusSnapshot> list);
}
