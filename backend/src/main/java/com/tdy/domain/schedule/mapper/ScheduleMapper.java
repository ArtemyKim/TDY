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

    /** 알림을 켠 일정 중 보낼 알림이 남은 것 (모든 사용자). from/to = YYYY-MM-DD */
    List<Schedule> findAlarmCandidates(@Param("from") String from, @Param("to") String to);
    /** 미리 알림 보냄 표시 — 이미 표시돼 있으면 0 */
    int markPreSent(@Param("id") long id);
    /** 출발 알림 보냄 표시 — 이미 표시돼 있으면 0 */
    int markLeadSent(@Param("id") long id);
}
