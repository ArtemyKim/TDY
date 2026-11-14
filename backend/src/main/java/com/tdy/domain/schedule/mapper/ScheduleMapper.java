package com.tdy.domain.schedule.mapper;

import java.util.List;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import com.tdy.domain.schedule.dto.Schedule;

/** schedules 매퍼 (XML: mapper/ScheduleMapper.xml). 스케줄러 일정 (API.md §11-1) — 모든 조회는 user_id 로 막는다. */
@Mapper
public interface ScheduleMapper {
    /** 내 일정 전부 (날짜·시각 순) */
    List<Schedule> findByUser(@Param("userId") long userId);
    /** 내 일정 하나. 남의 일정이면 null */
    Schedule findOne(@Param("userId") long userId, @Param("id") long id);
    /** 같은 구글 캘린더 일정을 이미 가져왔는지 */
    Schedule findByGcalId(@Param("userId") long userId, @Param("gcalId") String gcalId);
    int insert(Schedule s);
    /** 내 일정만 수정 (영향 행 수를 돌려준다) */
    int update(Schedule s);
    int delete(@Param("userId") long userId, @Param("id") long id);
}
