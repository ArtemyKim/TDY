package com.tdy.infra.external.gyeonggi;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.tdy.domain.bus.dto.Bus;
import com.tdy.domain.bus.dto.StopArrival;
import com.tdy.domain.route.dto.Route;
import com.tdy.domain.route.dto.RouteStop;
import com.tdy.domain.route.mapper.RouteMapper;
import com.tdy.domain.stop.dto.Stop;
import com.tdy.global.config.TdyProperties;
import com.tdy.infra.external.ArrivalApiException;

/**
 * 경기도 버스 공공데이터 클라이언트 (EI-01, EI-02, EI-03). LIVE 모드에서만 사용.
 *  - 노선 조회:   https://apis.data.go.kr/6410000/busrouteservice/v2/getBusRouteListv2, getBusRouteStationListv2
 *  - 위치 조회:   https://apis.data.go.kr/6410000/buslocationservice/v2/getBusLocationListv2
 *  - 도착 조회:   https://apis.data.go.kr/6410000/busarrivalservice/v2/getBusArrivalListv2
 * 응답은 JSON(format=json)으로 받아 방어적으로 파싱한다. 필드명이 바뀌면 이 클래스만 손보면 된다.
 */
public class GyeonggiBusClient {

    private static final Logger log = LoggerFactory.getLogger(GyeonggiBusClient.class);
    private static final String BASE = "https://apis.data.go.kr/6410000";

    private final RestClient rest;
    private final ObjectMapper om;
    private final String key;
    private final RouteMapper routeMapper;

    public GyeonggiBusClient(RestClient rest, ObjectMapper om, TdyProperties props, RouteMapper routeMapper) {
        this.rest = rest;
        this.om = om;
        this.key = props.getApi().getGyeonggiKey();
        this.routeMapper = routeMapper;
    }

    /** 노선의 실시간 차량 위치 (buslocationservice). 좌표는 DB 의 정류장 좌표로 대체한다 (API 가 좌표를 주지 않을 수 있음). */
    public List<Bus> fetchBuses(Route route) {
        String url = BASE + "/buslocationservice/v2/getBusLocationListv2?serviceKey=" + key
                + "&routeId=" + route.getRouteId() + "&format=json";
        JsonNode root = getJson(url);
        JsonNode list = firstNonMissing(root, "response", "msgBody", "busLocationList");
        List<RouteStop> stops = routeMapper.findStops(route.getRouteId());
        List<Bus> out = new ArrayList<>();
        for (JsonNode n : iterable(list)) {
            // 차량번호: 일부 노선(예: 231)은 plateNo 가 0 또는 빈값으로 온다 → vehId 로 대체, 그것도 없으면 순번
            String plate = cleanId(n.path("plateNo").asText(null));
            String vehId = cleanId(n.path("vehId").asText(null));
            if (plate == null) plate = vehId != null ? "차량 " + vehId : "차량 " + (out.size() + 1);
            if (vehId == null) vehId = plate;
            int seq = n.path("stationSeq").asInt(0);
            String stationId = n.path("stationId").asText(null);
            Integer seat = n.hasNonNull("remainSeatCnt") ? n.path("remainSeatCnt").asInt() : null;
            if (seat != null && seat < 0) seat = null; // -1 = 정보 없음
            RouteStop rs = stops.stream().filter(s -> s.getSeq() == seq).findFirst().orElse(null);
            // 좌표: API 가 주면 그 값, 아니면 DB 정류장 좌표, 그것도 없으면 null.
            // (삼항연산자 한 줄로 쓰면 double/Double 섞여 null 이 unboxing 되며 NPE 가 나므로 if 로 풀어 쓴다)
            Double lat = null, lng = null;
            if (n.hasNonNull("y") && n.hasNonNull("x")) {
                lat = n.path("y").asDouble();
                lng = n.path("x").asDouble();
            } else if (rs != null) {
                lat = rs.getLat();
                lng = rs.getLng();
            }
            boolean low = "1".equals(n.path("lowPlate").asText(""));
            String crowded = n.hasNonNull("crowded") ? crowdedText(n.path("crowded").asInt()) : Bus.congestionOf(seat);
            // 2층버스 여부만 좌석 예측 모델에 넘긴다. 버스위치 API 는 lowPlate 2 로 알려 준다 (plateType 4 도 2층)
            boolean doubleDecker = n.path("lowPlate").asInt(0) == 2 || n.path("plateType").asInt(0) == 4;
            out.add(new Bus(vehId, plate, lat, lng, seq, stationId != null ? stationId : (rs != null ? rs.getStopId() : null),
                    seat, crowded, low, doubleDecker));
        }
        return out;
    }

    /** 잔여 좌석을 주는 노선 유형 (직행좌석·좌석·광역급행·경기순환·준공영제직행좌석·농어촌 직행좌석/좌석). 그 외 유형은 좌석이 0 으로 와서 믿을 수 없다 */
    private static final Set<Integer> SEAT_ROUTE_TYPES = Set.of(11, 12, 14, 16, 17, 21, 22);

    /**
     * 정류장에 서는 모든 노선의 도착 예정 (busarrivalservice getBusArrivalListv2). 호출 1건으로 노선마다 앞의 2대까지 온다.
     * 실패하면 ArrivalApiException (한도 초과 · 미등록 키 · 그 밖의 오류).
     */
    public List<StopArrival> fetchStationArrivals(String stationId) {
        String url = BASE + "/busarrivalservice/v2/getBusArrivalListv2?serviceKey=" + key
                + "&stationId=" + stationId + "&format=json";
        String body;
        try {
            body = rest.get().uri(url).retrieve().body(String.class);
        } catch (RestClientResponseException e) {
            String err = e.getResponseBodyAsString();
            throw new ArrivalApiException(ArrivalApiException.reasonOf(e.getStatusCode().value(), err),
                    "경기도 도착정보 API HTTP " + e.getStatusCode().value(), e);
        } catch (Exception e) {
            throw new ArrivalApiException(ArrivalApiException.Reason.API_ERROR, "경기도 도착정보 API 호출 실패", e);
        }
        try {
            return parseStationArrivals(om.readTree(body));
        } catch (ArrivalApiException e) {
            throw e;
        } catch (Exception e) {
            throw new ArrivalApiException(ArrivalApiException.Reason.API_ERROR, "경기도 도착정보 API 응답 파싱 실패", e);
        }
    }

    /**
     * getBusArrivalListv2 응답 → 노선별 도착 예정. resultCode 0 = 정상, 4 = 결과 없음(빈 목록), 그 밖은 오류.
     * 두 번째 차가 없으면 predictTimeSec2 등이 null 이 아니라 빈 문자열로 온다.
     */
    public static List<StopArrival> parseStationArrivals(JsonNode root) {
        JsonNode header = firstNonMissing(root, "response", "msgHeader");
        int code = header.path("resultCode").asInt(-1);
        if (code == 4) return List.of();
        if (code != 0) {
            throw new ArrivalApiException(ArrivalApiException.reasonOf(200, root.toString()),
                    "경기도 도착정보 API 오류 resultCode=" + code + " " + header.path("resultMessage").asText(""), null);
        }
        List<StopArrival> out = new ArrayList<>();
        for (JsonNode n : iterable(firstNonMissing(root, "response", "msgBody", "busArrivalList"))) {
            boolean seatType = SEAT_ROUTE_TYPES.contains(n.path("routeTypeCd").asInt(0));
            List<StopArrival.Vehicle> vehicles = new ArrayList<>();
            for (String i : List.of("1", "2")) {
                StopArrival.Vehicle v = arrivalVehicle(n, i, seatType);
                if (v != null) vehicles.add(v);
            }
            out.add(new StopArrival(n.path("stationId").asText(null), n.path("routeId").asText(null),
                    n.hasNonNull("staOrder") ? n.path("staOrder").asInt() : null, vehicles));
        }
        return out;
    }

    /** i 번째(1|2) 도착 예정 차량. 도착 예정 시간이 비어 있으면 그 차는 없는 것 → null */
    private static StopArrival.Vehicle arrivalVehicle(JsonNode n, String i, boolean seatType) {
        String sec = n.path("predictTimeSec" + i).asText("").trim();
        String min = n.path("predictTime" + i).asText("").trim();
        if (sec.isEmpty() && min.isEmpty()) return null;
        int arrivalSec = !sec.isEmpty() ? n.path("predictTimeSec" + i).asInt() : n.path("predictTime" + i).asInt() * 60;
        String plate = cleanId(n.path("plateNo" + i).asText(null));
        String vehId = cleanId(n.path("vehId" + i).asText(null));
        Integer stopsBefore = n.path("locationNo" + i).asText("").isBlank() ? null : n.path("locationNo" + i).asInt();
        Integer seat = null;
        if (seatType && !n.path("remainSeatCnt" + i).asText("").isBlank()) {
            int s = n.path("remainSeatCnt" + i).asInt(-1);
            if (s >= 0) seat = s; // -1 = 정보 없음
        }
        int lowPlate = n.path("lowPlate" + i).asInt(0);
        String name = n.path("stationNm" + i).asText("").trim();
        return new StopArrival.Vehicle(vehId != null ? vehId : plate, plate, arrivalSec, stopsBefore,
                name.isEmpty() ? null : name, seat, crowdedText(n.path("crowded" + i).asInt(0)), lowPlate == 1, lowPlate == 2);
    }

    /**
     * 노선번호(일부)로 경기도 전체 노선 검색 (getBusRouteListv2?keyword=). FR-02 "서울·경기 노선 전체 대상".
     * 기본 정보(routeId, 번호, 유형)만 온다. 기점/종점/배차는 fetchRouteInfo 로 따로 받는다.
     */
    public List<Route> fetchRouteList(String keyword) {
        String url = BASE + "/busrouteservice/v2/getBusRouteListv2?serviceKey=" + key
                + "&keyword=" + org.springframework.web.util.UriUtils.encodeQueryParam(keyword, "UTF-8") + "&format=json";
        JsonNode list = firstNonMissing(getJson(url), "response", "msgBody", "busRouteList");
        List<Route> out = new ArrayList<>();
        for (JsonNode n : iterable(list)) {
            Route r = new Route();
            r.setRouteId(n.path("routeId").asText());
            r.setNumber(n.path("routeName").asText());
            r.setRegion("GG");
            r.setType(routeTypeText(n.path("routeTypeCd").asInt(0), n.path("routeTypeName").asText(null)));
            r.setIsExpress(r.getType() != null && r.getType().contains("광역"));
            out.add(r);
        }
        return out;
    }

    /** 정류장명으로 경기도 정류장 검색 (busstationservice getBusStationListv2?keyword=) */
    public List<Stop> fetchStationList(String keyword) {
        String url = BASE + "/busstationservice/v2/getBusStationListv2?serviceKey=" + key
                + "&keyword=" + org.springframework.web.util.UriUtils.encodeQueryParam(keyword, "UTF-8") + "&format=json";
        return parseStations(firstNonMissing(getJson(url), "response", "msgBody", "busStationList"));
    }

    /** 좌표 주변 경기도 정류장 (getBusStationAroundListv2?x=경도&y=위도) — 반경 500m 고정 API */
    public List<Stop> fetchStationsAround(double lat, double lng) {
        String url = BASE + "/busstationservice/v2/getBusStationAroundListv2?serviceKey=" + key
                + "&x=" + lng + "&y=" + lat + "&format=json";
        return parseStations(firstNonMissing(getJson(url), "response", "msgBody", "busStationAroundList"));
    }

    private static List<Stop> parseStations(JsonNode list) {
        List<Stop> out = new ArrayList<>();
        for (JsonNode n : iterable(list)) {
            if (!n.hasNonNull("x") || !n.hasNonNull("y")) continue;
            Stop s = new Stop();
            s.setStopId(n.path("stationId").asText());
            s.setName(n.path("stationName").asText());
            s.setStopNumber(n.path("mobileNo").asText(null));
            s.setRegion("GG");
            s.setLat(n.path("y").asDouble());
            s.setLng(n.path("x").asDouble());
            out.add(s);
        }
        return out;
    }

    /** 노선 기본 정보 (busrouteservice getBusRouteInfoItemv2). 실패 시 null. */
    public Route fetchRouteInfo(String routeId) {
        String url = BASE + "/busrouteservice/v2/getBusRouteInfoItemv2?serviceKey=" + key + "&routeId=" + routeId + "&format=json";
        JsonNode item = firstNonMissing(getJson(url), "response", "msgBody", "busRouteInfoItem");
        if (item.isMissingNode() || item.isNull()) return null;
        Route r = new Route();
        r.setRouteId(routeId);
        r.setNumber(item.path("routeName").asText());
        r.setRegion("GG");
        r.setType(routeTypeText(item.path("routeTypeCd").asInt(0), item.path("routeTypeName").asText(null)));
        r.setOrigin(item.path("startStationName").asText(null));
        r.setDestination(item.path("endStationName").asText(null));
        r.setIsExpress(r.getType() != null && r.getType().contains("광역"));
        r.setHeadwayMin(item.path("peekAlloc").asInt(0) > 0 ? item.path("peekAlloc").asInt() : null);
        r.setFirstBus(hhmm(item.path("upFirstTime").asText(null)));
        r.setLastBus(hhmm(item.path("upLastTime").asText(null)));
        return r;
    }

    /** 노선 경유 정류장 (getBusRouteStationListv2). RouteStop 의 stopId=stationId, stopNumber=mobileNo */
    public List<RouteStop> fetchRouteStations(String routeId) {
        String url = BASE + "/busrouteservice/v2/getBusRouteStationListv2?serviceKey=" + key + "&routeId=" + routeId + "&format=json";
        JsonNode list = firstNonMissing(getJson(url), "response", "msgBody", "busRouteStationList");
        List<RouteStop> out = new ArrayList<>();
        for (JsonNode n : iterable(list)) {
            RouteStop s = new RouteStop();
            s.setStopId(n.path("stationId").asText());
            s.setSeq(n.path("stationSeq").asInt());
            s.setName(n.path("stationName").asText());
            s.setStopNumber(n.path("mobileNo").asText(null));
            s.setLat(n.path("y").asDouble());
            s.setLng(n.path("x").asDouble());
            s.setDirection(n.path("turnYn").asText("").equals("Y") ? "회차" : null);
            out.add(s);
        }
        return out;
    }

    /** "0", "", "null" 처럼 의미 없는 값은 null 로 */
    static String cleanId(String s) {
        if (s == null) return null;
        s = s.trim();
        return (s.isEmpty() || s.equals("0") || s.equalsIgnoreCase("null")) ? null : s;
    }

    // ---- 내부 유틸 ----

    private JsonNode getJson(String url) {
        String body = rest.get().uri(url).retrieve().body(String.class);
        try {
            return om.readTree(body);
        } catch (Exception e) {
            log.warn("경기도 API 응답 파싱 실패: {}", body != null && body.length() > 200 ? body.substring(0, 200) : body);
            throw new IllegalStateException("경기도 API JSON 파싱 실패", e);
        }
    }

    /** 경로를 순서대로 따라가되, 중간 노드가 없으면 그대로 missing 반환 */
    static JsonNode firstNonMissing(JsonNode root, String... path) {
        JsonNode cur = root;
        for (String p : path) cur = cur.path(p);
        return cur;
    }

    static Iterable<JsonNode> iterable(JsonNode n) {
        if (n == null || n.isMissingNode() || n.isNull()) return List.of();
        if (n.isArray()) return n;
        return List.of(n); // 단건이면 객체로 올 수 있음
    }

    private static String crowdedText(int code) {
        return switch (code) { case 1 -> "여유"; case 2 -> "보통"; case 3, 4 -> "혼잡"; default -> null; };
    }

    private static String routeTypeText(int cd, String fallback) {
        return switch (cd) {
            case 11 -> "광역직행"; case 12 -> "광역좌석"; case 13 -> "일반"; case 14 -> "광역급행";
            case 15 -> "따복"; case 16 -> "경기순환"; case 21, 22 -> "농어촌"; case 30 -> "마을";
            default -> fallback;
        };
    }

    /** "0500" → "05:00" */
    static String hhmm(String s) {
        if (s == null) return null;
        s = s.trim();
        if (s.matches("\\d{2}:\\d{2}")) return s;
        if (s.matches("\\d{4}")) return s.substring(0, 2) + ":" + s.substring(2);
        return null;
    }
}
