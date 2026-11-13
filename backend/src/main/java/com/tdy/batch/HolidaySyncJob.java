package com.tdy.batch;

import java.time.Year;
import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import com.tdy.domain.holiday.dto.Holiday;
import com.tdy.domain.holiday.mapper.HolidayMapper;
import com.tdy.domain.holiday.service.HolidayService;
import com.tdy.global.config.TdyProperties;
import com.tdy.infra.external.holiday.HolidayApiClient;

/**
 * 공휴일 동기화 배치. 매일 04:00. 올해와 내년 공휴일을 공공데이터 특일정보 API 에서 받아 upsert 한다.
 * MOCK 모드에서는 시드(2026년 공휴일)를 그대로 쓴다.
 */
@Component
public class HolidaySyncJob {

    private static final Logger log = LoggerFactory.getLogger(HolidaySyncJob.class);

    private final TdyProperties props;
    private final HolidayApiClient client;
    private final HolidayMapper holidayMapper;
    private final HolidayService holidayService;

    public HolidaySyncJob(TdyProperties props, HolidayApiClient client, HolidayMapper holidayMapper, HolidayService holidayService) {
        this.props = props;
        this.client = client;
        this.holidayMapper = holidayMapper;
        this.holidayService = holidayService;
    }

    @Scheduled(cron = "0 0 4 * * *", zone = "Asia/Seoul")
    public void run() {
        if (props.isMockMode()) {
            log.info("[HolidaySyncJob] MOCK 모드 — 시드 데이터 사용");
            return;
        }
        int year = Year.now(com.tdy.global.common.TimeUtil.SEOUL).getValue();
        int total = 0;
        for (int y = year; y <= year + 1; y++) {
            List<Holiday> list = client.fetchYear(y);
            for (Holiday h : list) {
                holidayMapper.upsert(h);
                total++;
            }
        }
        holidayService.clearCache();
        log.info("[HolidaySyncJob] 공휴일 {}건 갱신", total);
    }
}
