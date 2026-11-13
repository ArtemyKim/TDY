package com.tdy.domain.routine.service;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZonedDateTime;

import org.springframework.stereotype.Component;

import com.tdy.global.common.TimeUtil;
import com.tdy.global.config.TdyProperties;

/**
 * 임시 지하철 시간표: 실시간·시간표 데이터 없이 "희망 승차 시각 − 배차 간격(tdy.subway.headway-min, 기본 5분)" 을 마지막 열차 도착으로 본다.
 * 즉 희망 09:00 이면 08:55 열차를 타는 것으로 계산. 서울 지하철 API 구현체가 생기면 이 클래스를 교체한다 (SubwayTimetable 참고).
 */
@Component
public class HeadwaySubwayTimetable implements SubwayTimetable {

    private final int headwayMin;

    public HeadwaySubwayTimetable(TdyProperties props) {
        this.headwayMin = Math.max(1, props.getSubway().getHeadwayMin());
    }

    @Override
    public ZonedDateTime lastTrainBefore(String line, String stationId, String stationName, LocalTime boardTime, LocalDate date) {
        return ZonedDateTime.of(date, boardTime, TimeUtil.SEOUL).minusMinutes(headwayMin);
    }

    @Override
    public String basis() {
        return "배차 " + headwayMin + "분 가정 (시간표 기반 · 실시간 없음)";
    }
}
