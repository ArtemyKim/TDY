package com.tdy.domain.routine.service;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZonedDateTime;

/**
 * 첫 구간이 지하철인 루틴의 "희망 승차 시각 이전 마지막 열차" 승강장 도착 시각 (임시 구조).
 * 지금은 HeadwaySubwayTimetable(배차 간격 상수) 하나뿐이고, 나중에 서울 지하철 실시간/시간표 API 구현체로 교체한다 —
 * 구현체를 @Primary 로 하나 더 두거나 이 빈을 바꾸면 RoutineTargetResolver 는 손대지 않아도 된다.
 */
public interface SubwayTimetable {

    /**
     * @param line        호선명 ("5호선", "김포골드라인")
     * @param stationId   역 ID (stations.station_id, 매칭 안 됐으면 null)
     * @param stationName 역 이름
     * @param boardTime   희망 승차 시각
     * @param date        날짜
     * @return boardTime 이전 마지막 열차의 도착 시각 (모르면 boardTime 그대로)
     */
    ZonedDateTime lastTrainBefore(String line, String stationId, String stationName, LocalTime boardTime, LocalDate date);

    /** 사람이 읽는 근거 ("배차 5분 가정") — 알림 화면 reason 에 쓴다 */
    String basis();
}
