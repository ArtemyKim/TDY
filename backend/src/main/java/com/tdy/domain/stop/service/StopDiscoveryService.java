package com.tdy.domain.stop.service;

import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import com.tdy.domain.stop.dto.Stop;
import com.tdy.domain.stop.mapper.StopMapper;
import com.tdy.global.config.TdyProperties;
import com.tdy.infra.external.gyeonggi.GyeonggiBusClient;
import com.tdy.infra.external.seoul.SeoulBusClient;

/**
 * 정류장을 공공데이터에서 찾아 DB 에 등록하는 서비스 (FR-01 주변 정류장, FR-02 정류장 검색).
 *
 * stops 테이블에는 "지금까지 연 노선의 정류장"만 들어 있다. 그래서 '구로구청' 같은 정류장을
 * 검색해도 그 정류장을 지나는 노선을 한 번도 안 열었으면 DB 에 없어서 안 나왔다.
 * LIVE 모드에서는 이름 검색·주변 조회 때 경기도/서울 정류장 API 를 같이 불러 DB 에 upsert 한 뒤
 * DB 에서 다시 읽는다. 같은 검색어/같은 위치는 1분 동안 API 를 다시 부르지 않는다.
 * 정류장을 지나는 노선 목록은 그 정류장을 열 때 route_stops 로 채워진다 (StopService.getDetail).
 */
@Service
public class StopDiscoveryService {

    private static final Logger log = LoggerFactory.getLogger(StopDiscoveryService.class);
    private static final long CACHE_MS = 60_000;

    private final TdyProperties props;
    private final StopMapper stopMapper;
    private final GyeonggiBusClient gyeonggi;
    private final SeoulBusClient seoul;
    private final Map<String, Long> recent = new LinkedHashMap<>();

    public StopDiscoveryService(TdyProperties props, StopMapper stopMapper, GyeonggiBusClient gyeonggi, SeoulBusClient seoul) {
        this.props = props;
        this.stopMapper = stopMapper;
        this.gyeonggi = gyeonggi;
        this.seoul = seoul;
    }

    /** 이름 검색 전에 호출 — 공공데이터에서 찾은 정류장을 DB 에 넣는다 */
    public void discoverByName(String keyword) {
        if (!props.getSync().isLiveDiscovery()) return; // 마스터 CSV 적재 후엔 DB 만 사용
        if (props.isMockMode() || keyword == null || keyword.trim().length() < 2) return;
        String k = keyword.trim();
        if (recently("name:" + k)) return;
        List<Stop> found = new ArrayList<>();
        if (!props.getApi().getGyeonggiKey().isBlank()) {
            try { found.addAll(gyeonggi.fetchStationList(k)); }
            catch (Exception e) { log.warn("[정류장검색] 경기도 조회 실패 '{}': {}", k, e.toString()); }
        }
        if (!props.getApi().getSeoulKey().isBlank()) {
            try { found.addAll(seoul.fetchStationList(k)); }
            catch (Exception e) { log.warn("[정류장검색] 서울 조회 실패 '{}': {}", k, e.toString()); }
        }
        upsertAll(found, "'" + k + "'");
    }

    /** 주변 조회 전에 호출 — 좌표를 약 100m 단위로 반올림해 캐시 키로 쓴다 */
    public void discoverAround(double lat, double lng, int radiusM) {
        if (!props.getSync().isLiveDiscovery() || props.isMockMode()) return;
        String key = String.format("pos:%.3f,%.3f", lat, lng);
        if (recently(key)) return;
        List<Stop> found = new ArrayList<>();
        if (!props.getApi().getGyeonggiKey().isBlank()) {
            try { found.addAll(gyeonggi.fetchStationsAround(lat, lng)); }
            catch (Exception e) { log.warn("[주변정류장] 경기도 조회 실패: {}", e.toString()); }
        }
        if (!props.getApi().getSeoulKey().isBlank()) {
            try { found.addAll(seoul.fetchStationsAround(lat, lng, Math.min(radiusM, 1000))); }
            catch (Exception e) { log.warn("[주변정류장] 서울 조회 실패: {}", e.toString()); }
        }
        upsertAll(found, key);
    }

    private synchronized boolean recently(String key) {
        long now = System.currentTimeMillis();
        recent.values().removeIf(t -> now - t > CACHE_MS);
        if (recent.containsKey(key)) return true;
        recent.put(key, now);
        return false;
    }

    private void upsertAll(List<Stop> found, String what) {
        int n = 0;
        OffsetDateTime now = OffsetDateTime.now();
        for (Stop s : found) {
            if (s.getStopId() == null || s.getStopId().isBlank() || s.getName() == null) continue;
            try {
                s.setSyncedAt(now);
                stopMapper.upsert(s);
                n++;
            } catch (Exception e) {
                log.warn("[정류장] 등록 실패 {} {}: {}", s.getStopId(), s.getName(), e.toString());
            }
        }
        if (n > 0) log.debug("[정류장] {} → {}건 등록/갱신", what, n);
    }
}
