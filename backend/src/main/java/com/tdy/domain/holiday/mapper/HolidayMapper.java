package com.tdy.domain.holiday.mapper;

import java.time.LocalDate;
import java.util.List;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import com.tdy.domain.holiday.dto.Holiday;

/**
 * holidays 매퍼 (XML: mapper/HolidayMapper.xml). 예측 입력(공휴일 여부)에 사용.
 */
@Mapper
public interface HolidayMapper {
    Holiday findByDate(@Param("date") LocalDate date);
    List<Holiday> findByYear(@Param("year") int year);
    int upsert(Holiday holiday);
}
