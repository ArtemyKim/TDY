package com.tdy.infra.external.seoul;

import java.util.ArrayList;
import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.client.RestClient;
import org.springframework.web.util.UriUtils;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.tdy.domain.stop.dto.Station;
import com.tdy.domain.stop.mapper.StationMapper;
import com.tdy.domain.subway.dto.SubwayArrival;
import com.tdy.domain.subway.dto.TrainPosition;
import com.tdy.global.config.TdyProperties;
import com.tdy.infra.external.SubwayClient;

/**
 * 서울 지하철 실시간 클라이언트 (EI-09). LIVE 모드 (SEOUL_SUBWAY_KEY 가 있을 때).
 *  - 도착: http://swopenapi.seoul.go.kr/api/subway/{key}/json/realtimeStationArrival/0/20/{역명}
 *  - 위치: http://swopenapi.seoul.go.kr/api/subway/{key}/json/realtimePosition/0/100/{호선명}
 */
public class SeoulSubwayClient implements SubwayClient {

    private static final Logger log = LoggerFactory.getLogger(SeoulSubwayClient.class);
    private static final String BASE = "http://swopenapi.seoul.go.kr/api/subway/";

    private final RestClient rest;
    private final ObjectMapper om;
    private final String key;
    private final StationMapper stationMapper;

    public SeoulSubwayClient(RestClient rest, ObjectMapper om, TdyProperties props, StationMapper stationMapper) {
        this.rest = rest;
        this.om = om;
        this.key = props.getApi().getSeoulSubwayKey();
        this.stationMapper = stationMapper;
    }

    @Override
    public List<SubwayArrival> fetchArrivals(String stationName) {
        String url = BASE + key + "/json/realtimeStationArrival/0/20/" + UriUtils.encodePathSegment(stationName, "UTF-8");
        JsonNode root = getJson(url);
        List<SubwayArrival> out = new ArrayList<>();
        for (JsonNode n : root.path("realtimeArrivalList")) {
            String updn = n.path("updnLine").asText("");
            String direction = updn.contains("상") || updn.contains("내선") ? "상행" : "하행";
            // 서울 열린데이터는 혼잡도를 주지 않으므로 null (API.md §6 congestion?)
            out.add(new SubwayArrival(lineName(n.path("subwayId").asText("")), direction,
                    n.path("bstatnNm").asText(null), n.path("barvlDt").asInt(0), null));
        }
        return out;
    }

    @Override
    public List<TrainPosition> fetchPositions(String line) {
        String url = BASE + key + "/json/realtimePosition/0/100/" + UriUtils.encodePathSegment(line, "UTF-8");
        JsonNode root = getJson(url);
        List<TrainPosition> out = new ArrayList<>();
        List<Station> stations = stationMapper.findByLine(line);
        for (JsonNode n : root.path("realtimePositionList")) {
            String stnName = n.path("statnNm").asText(null);
            Station st = stations.stream().filter(s -> s.getName().equals(stnName)).findFirst().orElse(null);
            out.add(new TrainPosition(n.path("trainNo").asText(null), st != null ? st.getStationId() : n.path("statnId").asText(null),
                    stnName, st != null ? st.getLat() : null, st != null ? st.getLng() : null,
                    "0".equals(n.path("updnLine").asText("")) ? "상행" : "하행"));
        }
        return out;
    }

    private JsonNode getJson(String url) {
        String body = rest.get().uri(url).retrieve().body(String.class);
        try {
            return om.readTree(body);
        } catch (Exception e) {
            log.warn("지하철 API 응답 파싱 실패: {}", body != null && body.length() > 200 ? body.substring(0, 200) : body);
            throw new IllegalStateException("지하철 API JSON 파싱 실패", e);
        }
    }

    /** subwayId 코드 → 호선명 */
    static String lineName(String id) {
        return switch (id) {
            case "1001" -> "1호선"; case "1002" -> "2호선"; case "1003" -> "3호선"; case "1004" -> "4호선";
            case "1005" -> "5호선"; case "1006" -> "6호선"; case "1007" -> "7호선"; case "1008" -> "8호선";
            case "1009" -> "9호선"; case "1065" -> "공항철도"; case "1063" -> "경의중앙선"; case "1077" -> "신분당선";
            case "1093" -> "김포골드라인"; default -> id;
        };
    }
}
