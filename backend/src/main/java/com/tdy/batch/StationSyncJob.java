package com.tdy.batch;

import java.time.OffsetDateTime;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.tdy.domain.stop.dto.Station;
import com.tdy.domain.stop.mapper.StationMapper;
import com.tdy.global.config.TdyProperties;

/**
 * 지하철 역사 마스터 동기화 배치 (EI-10 서울시 역사마스터 정보). 매일 03:30.
 * - MOCK 모드(또는 SEOUL_SUBWAY_KEY 없음): 시드 데이터 사용
 * - LIVE: http://openapi.seoul.go.kr:8088/{key}/json/subwayStationMaster/1/1000/ 를 받아 upsert
 */
@Component
public class StationSyncJob {

    private static final Logger log = LoggerFactory.getLogger(StationSyncJob.class);

    private final TdyProperties props;
    private final StationMapper stationMapper;
    private final RestClient rest;
    private final ObjectMapper om;

    public StationSyncJob(TdyProperties props, StationMapper stationMapper, RestClient externalRestClient, ObjectMapper om) {
        this.props = props;
        this.stationMapper = stationMapper;
        this.rest = externalRestClient;
        this.om = om;
    }

    @Scheduled(cron = "0 30 3 * * *", zone = "Asia/Seoul")
    public void run() {
        if (props.isMockMode() || !props.getApi().hasSeoulSubwayKey()) {
            log.info("[StationSyncJob] MOCK 모드 — 시드 데이터 사용");
            return;
        }
        int count = 0;
        try {
            for (int start = 1; start <= 2000; start += 1000) {
                String url = "http://openapi.seoul.go.kr:8088/" + props.getApi().getSeoulSubwayKey()
                        + "/json/subwayStationMaster/" + start + "/" + (start + 999) + "/";
                JsonNode rows = om.readTree(rest.get().uri(url).retrieve().body(String.class))
                        .path("subwayStationMaster").path("row");
                if (!rows.isArray() || rows.isEmpty()) break;
                for (JsonNode n : rows) {
                    Station s = new Station();
                    s.setStationId(n.path("BLDN_ID").asText(n.path("STATN_ID").asText()));
                    s.setName(n.path("BLDN_NM").asText(n.path("STATN_NM").asText()));
                    s.setLine(n.path("ROUTE").asText(n.path("LINE").asText()));
                    s.setLineColor(Station.defaultColor(s.getLine())); // 시드에 색이 있으면 upsert 가 유지한다
                    s.setLat(n.path("LAT").asDouble());
                    s.setLng(n.path("LOT").asDouble());
                    s.setSyncedAt(OffsetDateTime.now());
                    if (s.getStationId() == null || s.getStationId().isBlank()) continue;
                    stationMapper.upsert(s);
                    count++;
                }
            }
            log.info("[StationSyncJob] 역사 {}건 동기화", count);
        } catch (Exception e) {
            log.warn("[StationSyncJob] 실패: {}", e.toString());
        }
    }
}
