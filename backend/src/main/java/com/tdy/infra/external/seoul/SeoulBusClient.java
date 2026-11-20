package com.tdy.infra.external.seoul;

import java.util.ArrayList;
import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.tdy.domain.bus.dto.Bus;
import com.tdy.domain.bus.dto.StopArrival;
import com.tdy.domain.route.dto.PathPoint;
import com.tdy.domain.route.dto.Route;
import com.tdy.domain.route.dto.RouteStop;
import com.tdy.domain.stop.dto.Stop;
import com.tdy.global.config.TdyProperties;
import com.tdy.infra.external.ArrivalApiException;
import com.tdy.infra.external.gyeonggi.GyeonggiClean;

/**
 * 서울시 버스 공공데이터 클라이언트 (EI-04, EI-05, EI-06). LIVE 모드에서만 사용.
 *  - 노선 목록:   http://ws.bus.go.kr/api/rest/busRouteInfo/getBusRouteList
 *  - 경유 정류장: http://ws.bus.go.kr/api/rest/busRouteInfo/getStaionByRoute
 *  - 노선 형상:   http://ws.bus.go.kr/api/rest/busRouteInfo/getRoutePath
 *  - 차량 위치:   http://ws.bus.go.kr/api/rest/buspos/getBusPosByRtid
 *  - 도착 정보:   http://ws.bus.go.kr/api/rest/arrive/getArrInfoByRoute
 * resultType=json 으로 요청해 { msgBody: { itemList: [...] } } 구조를 방어적으로 파싱한다.
 */
public class SeoulBusClient {

    private static final Logger log = LoggerFactory.getLogger(SeoulBusClient.class);
    private static final String BASE = "http://ws.bus.go.kr/api/rest";

    private final RestClient rest;
    private final ObjectMapper om;
    private final String key;

    public SeoulBusClient(RestClient rest, ObjectMapper om, TdyProperties props) {
        this.rest = rest;
        this.om = om;
        this.key = props.getApi().getSeoulKey();
    }

    /** 노선 차량 위치 (getBusPosByRtid). 서울 일반 버스는 잔여 좌석이 없으므로 remainSeat=null, 혼잡도(congetion) 만. */
    public List<Bus> fetchBuses(Route route) {
        String url = BASE + "/buspos/getBusPosByRtid?serviceKey=" + key + "&busRouteId=" + route.getRouteId() + "&resultType=json";
        JsonNode list = getJson(url).path("msgBody").path("itemList");
        List<Bus> out = new ArrayList<>();
        for (JsonNode n : iterable(list)) {
            String vehId = GyeonggiClean.clean(n.path("vehId").asText(null));
            String plate = GyeonggiClean.clean(n.path("plainNo").asText(null));   // 서울은 plainNo 가 차량번호
            if (plate == null) plate = vehId != null ? "차량 " + vehId : "차량 " + (out.size() + 1);
            if (vehId == null) vehId = plate;
            Double lat = n.hasNonNull("gpsY") ? n.path("gpsY").asDouble() : null;
            Double lng = n.hasNonNull("gpsX") ? n.path("gpsX").asDouble() : null;
            int seq = n.path("sectOrd").asInt(0);
            String stopId = n.path("lastStnId").asText(null);
            Integer seat = n.hasNonNull("remainSeat") ? n.path("remainSeat").asInt() : null;
            if (seat != null && seat < 0) seat = null;
            String congestion = n.hasNonNull("congetion") ? congestionText(n.path("congetion").asInt()) : Bus.congestionOf(seat);
            boolean low = "1".equals(n.path("busType").asText(""));
            out.add(new Bus(vehId, plate, lat, lng, seq, stopId, seat, congestion, low, false));
        }
        return out;
    }

    /**
     * 정류장에 서는 모든 노선의 도착 예정 (stationinfo/getStationByUid?arsId=정류소번호 5자리). 호출 1건으로 노선마다 앞의 2대까지 온다.
     * 공공데이터포털 "정류소정보조회 서비스" 활용신청이 필요하다. 실패하면 ArrivalApiException.
     */
    public List<StopArrival> fetchStationArrivals(String arsId) {
        return fetchArrivals(BASE + "/stationinfo/getStationByUid?serviceKey=" + key + "&arsId=" + arsId + "&resultType=json");
    }

    /**
     * 노선의 모든 정류장별 도착 예정 (arrive/getArrInfoByRouteAll). 호출 1건으로 정류장마다 앞의 2대까지 온다.
     * 실패하면 ArrivalApiException.
     */
    public List<StopArrival> fetchRouteArrivals(String routeId) {
        return fetchArrivals(BASE + "/arrive/getArrInfoByRouteAll?serviceKey=" + key + "&busRouteId=" + routeId + "&resultType=json");
    }

    private List<StopArrival> fetchArrivals(String url) {
        String body;
        try {
            body = rest.get().uri(url).retrieve().body(String.class);
        } catch (RestClientResponseException e) {
            String err = e.getResponseBodyAsString();
            throw new ArrivalApiException(ArrivalApiException.reasonOf(e.getStatusCode().value(), err),
                    "서울 도착정보 API HTTP " + e.getStatusCode().value(), e);
        } catch (Exception e) {
            throw new ArrivalApiException(ArrivalApiException.Reason.API_ERROR, "서울 도착정보 API 호출 실패", e);
        }
        try {
            return parseArrivals(om.readTree(body));
        } catch (ArrivalApiException e) {
            throw e;
        } catch (Exception e) {
            throw new ArrivalApiException(ArrivalApiException.Reason.API_ERROR, "서울 도착정보 API 응답 파싱 실패", e);
        }
    }

    /**
     * getStationByUid · getArrInfoByRouteAll 응답 → 정류장·노선별 도착 예정 (두 응답의 항목 이름이 같다).
     * headerCd 0 = 정상, 4 = 결과 없음(빈 목록), 그 밖은 오류.
     * traTime1/2 는 문서에 "(분)" 으로 적혀 있지만 실제 값은 초다 (arrmsg "3분6초후" ↔ 186).
     * 좌석: 문서의 재차 구분·인원(rerdieDiv/rerideNum)이 실제 응답과 달라 잔여 좌석으로 쓰지 않는다 → remainSeat 는 항상 null.
     */
    public static List<StopArrival> parseArrivals(JsonNode root) {
        String code = root.path("msgHeader").path("headerCd").asText("");
        if ("4".equals(code)) return List.of();
        if (!"0".equals(code)) {
            throw new ArrivalApiException(ArrivalApiException.reasonOf(200, root.toString()),
                    "서울 도착정보 API 오류 headerCd=" + code + " " + root.path("msgHeader").path("headerMsg").asText(""), null);
        }
        List<StopArrival> out = new ArrayList<>();
        for (JsonNode n : iterable(root.path("msgBody").path("itemList"))) {
            Integer staOrd = n.path("staOrd").asText("").isBlank() ? null : n.path("staOrd").asInt();
            List<StopArrival.Vehicle> vehicles = new ArrayList<>();
            for (String i : List.of("1", "2")) {
                StopArrival.Vehicle v = arrivalVehicle(n, i, staOrd);
                if (v != null) vehicles.add(v);
            }
            out.add(new StopArrival(n.path("stId").asText(null), n.path("busRouteId").asText(null), staOrd, vehicles));
        }
        return out;
    }

    /** i 번째(1|2) 도착 예정 차량. 차량 ID 가 0 이면 그 차는 없는 것(출발대기·운행종료) → null */
    private static StopArrival.Vehicle arrivalVehicle(JsonNode n, String i, Integer staOrd) {
        String vehId = GyeonggiClean.clean(n.path("vehId" + i).asText(null));
        if (vehId == null || n.path("traTime" + i).asText("").isBlank()) return null;
        String plate = GyeonggiClean.clean(n.path("plainNo" + i).asText(null));
        int sectOrd = n.path("sectOrd" + i).asInt(0);
        Integer stopsBefore = staOrd != null && sectOrd > 0 ? Math.max(0, staOrd - sectOrd) : null;
        String name = n.path("stationNm" + i).asText("").trim();
        return new StopArrival.Vehicle(vehId, plate, n.path("traTime" + i).asInt(), stopsBefore,
                name.isEmpty() || "null".equals(name) ? null : name, null,
                congestionText(n.path("congestion" + i).asInt(0)), "1".equals(n.path("busType" + i).asText("")), false);
    }

    /** 노선번호로 노선 목록 (getBusRouteList?strSrch=) */
    public List<Route> fetchRouteList(String number) {
        String url = BASE + "/busRouteInfo/getBusRouteList?serviceKey=" + key + "&strSrch=" + number + "&resultType=json";
        JsonNode list = getJson(url).path("msgBody").path("itemList");
        List<Route> out = new ArrayList<>();
        for (JsonNode n : iterable(list)) {
            Route r = new Route();
            r.setRouteId(n.path("busRouteId").asText());
            r.setNumber(n.path("busRouteNm").asText());
            r.setRegion("SEOUL");
            r.setType(routeTypeText(n.path("routeType").asInt(0)));
            r.setOrigin(n.path("stStationNm").asText(null));
            r.setDestination(n.path("edStationNm").asText(null));
            r.setIsExpress("광역".equals(r.getType()));
            r.setHeadwayMin(n.path("term").asInt(0) > 0 ? n.path("term").asInt() : null);
            r.setFirstBus(hhmm(n.path("firstBusTm").asText(null)));
            r.setLastBus(hhmm(n.path("lastBusTm").asText(null)));
            out.add(r);
        }
        return out;
    }

    /** 정류장명으로 서울 정류장 검색 (stationinfo/getStationByName?stSrch=). tmX/tmY 는 이름과 달리 WGS84 경도/위도 */
    public List<Stop> fetchStationList(String keyword) {
        String url = BASE + "/stationinfo/getStationByName?serviceKey=" + key
                + "&stSrch=" + org.springframework.web.util.UriUtils.encodeQueryParam(keyword, "UTF-8") + "&resultType=json";
        return parseStations(getJson(url).path("msgBody").path("itemList"));
    }

    /** 좌표 주변 서울 정류장 (stationinfo/getStationByPos?tmX=경도&tmY=위도&radius=m) */
    public List<Stop> fetchStationsAround(double lat, double lng, int radiusM) {
        String url = BASE + "/stationinfo/getStationByPos?serviceKey=" + key
                + "&tmX=" + lng + "&tmY=" + lat + "&radius=" + radiusM + "&resultType=json";
        return parseStations(getJson(url).path("msgBody").path("itemList"));
    }

    private static List<Stop> parseStations(JsonNode list) {
        List<Stop> out = new ArrayList<>();
        for (JsonNode n : iterable(list)) {
            double lat = n.path("tmY").asDouble(n.path("gpsY").asDouble(0));
            double lng = n.path("tmX").asDouble(n.path("gpsX").asDouble(0));
            if (lat == 0 || lng == 0) continue;
            String arsId = n.path("arsId").asText(null);
            if (arsId != null && (arsId.isBlank() || "0".equals(arsId))) arsId = null; // 가상 정류장
            Stop s = new Stop();
            s.setStopId(n.path("stId").asText(n.path("stationId").asText()));
            s.setName(n.path("stNm").asText(n.path("stationNm").asText()));
            s.setStopNumber(arsId);
            s.setRegion("SEOUL");
            s.setLat(lat);
            s.setLng(lng);
            out.add(s);
        }
        return out;
    }

    /** 노선 경유 정류장 (getStaionByRoute). stopId=station, stopNumber=arsId */
    public List<RouteStop> fetchRouteStations(String routeId) {
        String url = BASE + "/busRouteInfo/getStaionByRoute?serviceKey=" + key + "&busRouteId=" + routeId + "&resultType=json";
        JsonNode list = getJson(url).path("msgBody").path("itemList");
        List<RouteStop> out = new ArrayList<>();
        for (JsonNode n : iterable(list)) {
            RouteStop s = new RouteStop();
            s.setStopId(n.path("station").asText());
            s.setSeq(n.path("seq").asInt());
            s.setName(n.path("stationNm").asText());
            s.setStopNumber(n.path("arsId").asText(null));
            s.setLat(n.path("gpsY").asDouble());
            s.setLng(n.path("gpsX").asDouble());
            s.setDirection(n.path("direction").asText(null));
            out.add(s);
        }
        return out;
    }

    /** 노선 형상 (getRoutePath) */
    public List<PathPoint> fetchRoutePath(String routeId) {
        String url = BASE + "/busRouteInfo/getRoutePath?serviceKey=" + key + "&busRouteId=" + routeId + "&resultType=json";
        JsonNode list = getJson(url).path("msgBody").path("itemList");
        List<PathPoint> out = new ArrayList<>();
        for (JsonNode n : iterable(list)) {
            out.add(new PathPoint(n.path("gpsY").asDouble(), n.path("gpsX").asDouble()));
        }
        return out;
    }

    private JsonNode getJson(String url) {
        String body = rest.get().uri(url).retrieve().body(String.class);
        try {
            JsonNode root = om.readTree(body);
            String code = root.path("msgHeader").path("headerCd").asText("0");
            if (!"0".equals(code) && !"4".equals(code)) { // 4 = 결과 없음
                throw new IllegalStateException("서울 API 오류 headerCd=" + code + " " + root.path("msgHeader").path("headerMsg").asText());
            }
            return root;
        } catch (IllegalStateException e) {
            throw e;
        } catch (Exception e) {
            log.warn("서울 API 응답 파싱 실패: {}", body != null && body.length() > 200 ? body.substring(0, 200) : body);
            throw new IllegalStateException("서울 API JSON 파싱 실패", e);
        }
    }

    static Iterable<JsonNode> iterable(JsonNode n) {
        if (n == null || n.isMissingNode() || n.isNull()) return List.of();
        if (n.isArray()) return n;
        return List.of(n);
    }

    private static String congestionText(int code) {
        return switch (code) { case 3 -> "여유"; case 4 -> "보통"; case 5, 6 -> "혼잡"; default -> null; };
    }

    private static String routeTypeText(int code) {
        return switch (code) {
            case 1 -> "공항"; case 2 -> "마을"; case 3 -> "간선"; case 4 -> "지선"; case 5 -> "순환";
            case 6 -> "광역"; case 7 -> "인천"; case 8 -> "경기"; case 9 -> "폐지"; default -> "기타";
        };
    }

    static String hhmm(String s) {
        if (s == null) return null;
        s = s.trim();
        if (s.length() >= 12) return s.substring(8, 10) + ":" + s.substring(10, 12); // yyyyMMddHHmmss
        if (s.matches("\\d{4}")) return s.substring(0, 2) + ":" + s.substring(2);
        if (s.matches("\\d{2}:\\d{2}.*")) return s.substring(0, 5);
        return null;
    }
}
