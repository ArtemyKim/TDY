package com.tdy.domain.schedule.mapper;

import java.util.List;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import com.tdy.domain.schedule.dto.Schedule;

/** schedules 매퍼 (XML: mapper/ScheduleMapper.xml). 모든 조회·수정은 user_id 로 본인 것만 */
@Mapper
public interface ScheduleMapper {
    List<Schedule> findByUser(@Param("userId") long userId);
    Schedule findById(@Param("id") long id, @Param("userId") long userId);
    int insert(Schedule s);
    int update(Schedule s);
    int delete(@Param("id") long id, @Param("userId") long userId);
}
