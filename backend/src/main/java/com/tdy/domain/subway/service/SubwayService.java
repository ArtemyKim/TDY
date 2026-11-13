package com.tdy.domain.subway.service;

import java.time.ZonedDateTime;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import com.tdy.domain.stop.dto.Station;
import com.tdy.domain.stop.service.StopService;
import com.tdy.domain.subway.dto.StationArrivalsResponse;
import com.tdy.domain.subway.dto.SubwayArrival;
import com.tdy.domain.subway.dto.SubwayPositionsResponse;
import com.tdy.domain.subway.dto.TrainPosition;
import com.tdy.global.common.TimeUtil;
import com.tdy.infra.external.SubwayClient;

/**
 * 지하철 실시간 서비스 (FR-02, EI-09). 호출 결과를 30초 캐시하고, 실패 시 마지막 정상값을 stale=true 로 돌려준다 (NFR-02).
 */
@Service
public class SubwayService {

    private static final Logger log = LoggerFactory.getLogger(SubwayService.class);
    private static final long CACHE_SEC = 30;

    private record Cached<T>(T value, ZonedDateTime at) {}

    private final SubwayClient client;
    private final StopService stopService;
    private final Map<String, Cached<List<SubwayArrival>>> arrivalCache = new ConcurrentHashMap<>();
    private final Map<String, Cached<List<TrainPosition>>> positionCache = new ConcurrentHashMap<>();

    public SubwayService(SubwayClient client, StopService stopService) {
        this.client = client;
        this.stopService = stopService;
    }

    public StationArrivalsResponse arrivals(String stationId) {
        Station st = stopService.getStation(stationId);
        Cached<List<SubwayArrival>> c = arrivalCache.get(stationId);
        if (c != null && c.at().plusSeconds(CACHE_SEC).isAfter(TimeUtil.now())) {
            return new StationArrivalsResponse(stationId, c.value(), TimeUtil.iso(c.at()), false);
        }
        try {
            List<SubwayArrival> list = client.fetchArrivals(st.getName());
            // 역 이름이 같은 다른 호선 결과가 섞일 수 있어 같은 호선만 남긴다 (없으면 전체)
            List<SubwayArrival> filtered = list.stream().filter(a -> st.getLine().equals(a.line())).toList();
            if (filtered.isEmpty()) filtered = list;
            Cached<List<SubwayArrival>> n = new Cached<>(filtered, TimeUtil.now());
            arrivalCache.put(stationId, n);
            return new StationArrivalsResponse(stationId, filtered, TimeUtil.iso(n.at()), false);
        } catch (Exception e) {
            log.warn("지하철 도착정보 조회 실패 station={}: {}", stationId, e.toString());
            if (c != null) return new StationArrivalsResponse(stationId, c.value(), TimeUtil.iso(c.at()), true);
            return new StationArrivalsResponse(stationId, List.of(), TimeUtil.iso(TimeUtil.now()), true);
        }
    }

    public SubwayPositionsResponse positions(String line) {
        Cached<List<TrainPosition>> c = positionCache.get(line);
        if (c != null && c.at().plusSeconds(CACHE_SEC).isAfter(TimeUtil.now())) {
            return new SubwayPositionsResponse(line, c.value(), TimeUtil.iso(c.at()), false);
        }
        try {
            List<TrainPosition> list = client.fetchPositions(line);
            Cached<List<TrainPosition>> n = new Cached<>(list, TimeUtil.now());
            positionCache.put(line, n);
            return new SubwayPositionsResponse(line, list, TimeUtil.iso(n.at()), false);
        } catch (Exception e) {
            log.warn("지하철 위치 조회 실패 line={}: {}", line, e.toString());
            if (c != null) return new SubwayPositionsResponse(line, c.value(), TimeUtil.iso(c.at()), true);
            return new SubwayPositionsResponse(line, List.of(), TimeUtil.iso(TimeUtil.now()), true);
        }
    }
}
