package com.tdy.domain.bus.service;

import java.time.Duration;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import com.tdy.domain.bus.dto.StopArrival;
import com.tdy.domain.stop.dto.Stop;
import com.tdy.global.common.TimeUtil;
import com.tdy.global.config.TdyProperties;
import com.tdy.infra.external.ArrivalApiException;
import com.tdy.infra.external.ArrivalClient;

/**
 * 정류장 도착정보를 요청이 있을 때만 조회하고 폴링 주기(tdy.realtime.poll-seconds)만큼 기억한다 (API 한도 보호).
 * 화면이 30초마다 다시 요청해도 정류장당 호출은 주기당 1건이고, 아무도 보지 않으면 호출하지 않는다.
 * 호출 실패도 같은 시간 동안 기억한다 — 한도 초과 상태에서 요청마다 다시 호출하지 않기 위해서다.
 */
@Component
public class StopArrivalFetcher {

    private static final Logger log = LoggerFactory.getLogger(StopArrivalFetcher.class);
    /** 기억해 둔 정류장이 이보다 많아지면 지난 것들을 지운다 */
    private static final int CLEANUP_SIZE = 2000;

    /**
     * 조회 결과. failure 가 null 이 아니면 호출 실패 (rows 는 빈 목록).
     * @param fetchedAt 조회(시도) 시각 — 도착 예정 초는 이 시각 기준이다
     */
    public record Result(List<StopArrival> rows, ZonedDateTime fetchedAt, ArrivalApiException.Reason failure) {

        /** 이 노선의 도착 예정. 노선이 같은 정류장을 두 번 지나면 순번이 맞는 쪽. 응답에 없으면 null */
        public StopArrival find(String routeId, Integer stopSeq) {
            StopArrival any = null;
            for (StopArrival a : rows) {
                if (!routeId.equals(a.routeId())) continue;
                if (stopSeq != null && stopSeq.equals(a.stopSeq())) return a;
                if (any == null) any = a;
            }
            return any;
        }
    }

    private final ArrivalClient client;
    private final Duration ttl;
    private final Map<String, Result> cache = new ConcurrentHashMap<>();

    public StopArrivalFetcher(ArrivalClient client, TdyProperties props) {
        this.client = client;
        this.ttl = Duration.ofSeconds(props.getRealtime().getPollSeconds());
    }

    public Result get(Stop stop) {
        ZonedDateTime now = TimeUtil.now();
        Result cached = cache.get(stop.getStopId());
        if (cached != null && Duration.between(cached.fetchedAt(), now).compareTo(ttl) < 0) return cached;
        Result r;
        try {
            r = new Result(client.fetchStopArrivals(stop), now, null);
        } catch (ArrivalApiException e) {
            log.warn("도착정보 조회 실패 stopId={} ({}) 사유={}: {}", stop.getStopId(), stop.getName(), e.getReason(), e.getMessage());
            r = new Result(List.of(), now, e.getReason());
        } catch (Exception e) {
            log.warn("도착정보 조회 실패 stopId={} ({}): {}", stop.getStopId(), stop.getName(), e.toString());
            r = new Result(List.of(), now, ArrivalApiException.Reason.API_ERROR);
        }
        if (cache.size() > CLEANUP_SIZE) {
            cache.values().removeIf(x -> Duration.between(x.fetchedAt(), now).compareTo(ttl) >= 0);
        }
        cache.put(stop.getStopId(), r);
        return r;
    }
}
