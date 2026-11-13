package com.tdy;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * 탈때야(TDY) 백엔드 진입점.
 * - @EnableScheduling: 실시간 폴링(NFR-01), 루틴 알람(FR-07), 일일 배치 잡이 @Scheduled 로 동작한다.
 */
@SpringBootApplication
@EnableScheduling
public class TdyApplication {

    public static void main(String[] args) {
        SpringApplication.run(TdyApplication.class, args);
    }
}
