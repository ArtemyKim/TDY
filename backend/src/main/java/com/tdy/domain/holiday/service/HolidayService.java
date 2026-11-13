package com.tdy.domain.holiday.service;

import java.time.LocalDate;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import org.springframework.stereotype.Service;

import com.tdy.domain.holiday.mapper.HolidayMapper;

/**
 * 공휴일 판별 서비스. 예측(FR-05)·루틴(FR-07)에서 "오늘이 공휴일인가"를 묻는다. 결과는 날짜별로 메모리 캐시.
 */
@Service
public class HolidayService {

    private final HolidayMapper holidayMapper;
    private final Map<LocalDate, Boolean> cache = new ConcurrentHashMap<>();

    public HolidayService(HolidayMapper holidayMapper) {
        this.holidayMapper = holidayMapper;
    }

    public boolean isHoliday(LocalDate date) {
        return cache.computeIfAbsent(date, d -> {
            try {
                return holidayMapper.findByDate(d) != null;
            } catch (Exception e) {
                return false;
            }
        });
    }

    /** 배치가 공휴일을 갱신한 뒤 캐시를 비울 때 사용 */
    public void clearCache() {
        cache.clear();
    }
}
