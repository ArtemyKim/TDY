package com.tdy.domain.routine.mapper;

import java.time.LocalDate;
import java.util.List;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import com.tdy.domain.routine.dto.Routine;
import com.tdy.domain.routine.dto.RoutineDaily;
import com.tdy.domain.routine.dto.RoutineItinerary;

/** routines / routine_itineraries / routine_daily 매퍼 (XML: mapper/RoutineMapper.xml). FR-06, FR-07. */
@Mapper
public interface RoutineMapper {
    List<Routine> findByUser(@Param("userId") long userId);
    Routine findById(@Param("id") long id);
    /** 스케줄러용: enabled=true 전체 */
    List<Routine> findAllEnabled();
    int insert(Routine r);
    int update(Routine r);
    int updateEnabled(@Param("id") long id, @Param("enabled") boolean enabled);
    int updateShowOnMap(@Param("id") long id, @Param("showOnMap") boolean showOnMap);
    int delete(@Param("id") long id, @Param("userId") long userId);

    // ---- 선택 경로 (priority 순). itineraryJson/selectedJson 은 서비스가 객체로 풀어 준다 ----
    List<RoutineItinerary> findItineraries(@Param("routineId") long routineId);
    int deleteItineraries(@Param("routineId") long routineId);
    int insertItinerary(RoutineItinerary it);

    // ---- 오늘 상태 ----
    RoutineDaily findDaily(@Param("routineId") long routineId, @Param("date") LocalDate date);
    /** 없을 때만 빈 행 생성 (ON CONFLICT DO NOTHING) */
    int insertDailyIfAbsent(@Param("routineId") long routineId, @Param("date") LocalDate date);
    int updateDaily(RoutineDaily d);

    /** 그날의 알림 발송·출발·탑승 기록과 "오늘만 바꾼 대상"을 지운다 (루틴을 고쳐 알림 시각이 바뀌었을 때 다시 울리게) */
    int resetDailyAlarms(@Param("routineId") long routineId, @Param("date") LocalDate date);
}
