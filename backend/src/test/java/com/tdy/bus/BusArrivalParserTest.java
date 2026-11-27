package com.tdy.bus;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.junit.jupiter.api.Test;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.tdy.domain.bus.dto.StopArrival;
import com.tdy.infra.external.ArrivalApiException;
import com.tdy.infra.external.ArrivalApiException.Reason;
import com.tdy.infra.external.gyeonggi.GyeonggiBusClient;
import com.tdy.infra.external.seoul.SeoulBusClient;

/**
 * 도착정보 API 파서 테스트 (네트워크·DB 없음). 응답 예시는 2026-11-19 실제 응답의 구조·숫자를 따르되 필요한 항목만 줄였다.
 * 경기 M4403 줄과 일부 정류장 이름·정류장 ID·두 번째 차량번호는 테스트용으로 만든 값이다.
 */
class BusArrivalParserTest {

    private static final ObjectMapper OM = new ObjectMapper();

    /** 경기 getBusArrivalListv2 — 야탑역(206000108). 두 번째 차가 없는 노선은 값이 빈 문자열로 온다 */
    private static final String GG = """
            {"response":{"comMsgHeader":"","msgHeader":{"queryTime":"2026-11-19 21:17:14.112","resultCode":0,"resultMessage":"정상적으로 처리되었습니다."},
             "msgBody":{"busArrivalList":[
              {"crowded1":1,"crowded2":1,"flag":"PASS","locationNo1":13,"locationNo2":29,"lowPlate1":0,"lowPlate2":0,
               "plateNo1":"경기70바1969","plateNo2":"경기70바1982","predictTime1":23,"predictTime2":39,"remainSeatCnt1":0,"remainSeatCnt2":0,
               "routeId":204000145,"routeName":"누리1","routeTypeCd":13,"staOrder":63,"stationId":206000108,
               "stationNm1":"성남시청","stationNm2":"모란역","vehId1":204000746,"vehId2":204000759,
               "predictTimeSec1":1379,"predictTimeSec2":2377,"stateCd1":2,"stateCd2":0},
              {"crowded1":1,"crowded2":0,"flag":"PASS","locationNo1":7,"locationNo2":"","lowPlate1":1,"lowPlate2":"",
               "plateNo1":"경기77바1943","plateNo2":"","predictTime1":11,"predictTime2":"","remainSeatCnt1":0,"remainSeatCnt2":0,
               "routeId":206000003,"routeName":300,"routeTypeCd":13,"staOrder":18,"stationId":206000108,
               "stationNm1":"롯데백화점.수내역","stationNm2":"","vehId1":204000357,"vehId2":"",
               "predictTimeSec1":678,"predictTimeSec2":"","stateCd1":1},
              {"crowded1":0,"crowded2":0,"flag":"PASS","locationNo1":3,"locationNo2":"","lowPlate1":2,"lowPlate2":"",
               "plateNo1":"경기77바2046","plateNo2":"","predictTime1":6,"predictTime2":"","remainSeatCnt1":44,"remainSeatCnt2":"",
               "routeId":234000995,"routeName":"M4403","routeTypeCd":14,"staOrder":32,"stationId":206000108,
               "stationNm1":"판교역","stationNm2":"","vehId1":234001234,"vehId2":"",
               "predictTimeSec1":"","predictTimeSec2":"","stateCd1":0}
             ]}}}
            """;

    /** 서울 getStationByUid — 종로2가사거리(arsId 01001). 한 줄은 두 번째 차가 없는(vehId2 = 0) 경우로 줄였다 */
    private static final String SEOUL_STATION = """
            {"msgHeader":{"headerMsg":"정상적으로 처리되었습니다.","headerCd":"0","itemCount":0},
             "msgBody":{"itemList":[
              {"stId":"100000001","stNm":"종로2가사거리","arsId":"01001","busRouteId":"100100073","rtNm":"470","routeType":"3","staOrd":"62",
               "vehId1":"113062120","plainNo1":null,"sectOrd1":"61","stationNm1":"국가인권위.안중근활동터","traTime1":"337","busType1":"1",
               "vehId2":"113062129","plainNo2":null,"sectOrd2":"58","stationNm2":"한남대교전망카페.압구정선착장","traTime2":"854","busType2":"1",
               "arrmsg1":"5분후[1번째 전]","arrmsg2":"14분후[4번째 전]","rerdieDiv1":"4","rerideNum1":"23","congestion1":"3","congestion2":"3"},
              {"stId":"100000001","stNm":"종로2가사거리","arsId":"01001","busRouteId":"123000010","rtNm":"741","routeType":"3","staOrd":"73",
               "vehId1":"123060222","plainNo1":null,"sectOrd1":"73","stationNm1":"종로2가사거리","traTime1":"87","busType1":"1",
               "vehId2":"0","plainNo2":" ","sectOrd2":"0","stationNm2":null,"traTime2":"0","busType2":"0",
               "arrmsg1":"곧 도착","arrmsg2":"출발대기","congestion1":"5","congestion2":"0"}
             ]}}
            """;

    /** 서울 getArrInfoByRouteAll — 9401(100100389). 1번 정류장은 접근 중인 차가 없고, 26번(서초IC)은 고속도로 구간 */
    private static final String SEOUL_ROUTE = """
            {"msgHeader":{"headerMsg":"정상적으로 처리되었습니다.","headerCd":"0","itemCount":0},
             "msgBody":{"itemList":[
              {"stId":"206000498","stNm":"구미동차고지앞","busRouteId":"100100389","staOrd":"1",
               "vehId1":"0","plainNo1":" ","sectOrd1":"0","stationNm1":null,"traTime1":"0","busType1":"0",
               "vehId2":"0","plainNo2":" ","sectOrd2":"0","stationNm2":null,"traTime2":"0","busType2":"0"},
              {"stId":"121000941","stNm":"서초IC(가상)","busRouteId":"100100389","staOrd":"26",
               "vehId1":"107017462","plainNo1":"서울74사2316","sectOrd1":"24","stationNm1":"옛골(가상)","traTime1":"526","busType1":"0",
               "vehId2":"107017396","plainNo2":"서울74사2315","sectOrd2":"24","stationNm2":"옛골(가상)","traTime2":"554","busType2":"0",
               "rerdie_Div1":"1","reride_Num1":"40"}
             ]}}
            """;

    @Test
    void 경기_정류장_도착_초단위_값과_빈_두번째_차() throws Exception {
        List<StopArrival> list = GyeonggiBusClient.parseStationArrivals(OM.readTree(GG));
        assertEquals(3, list.size());

        StopArrival nuri = list.get(0);
        assertEquals("206000108", nuri.stopId());
        assertEquals("204000145", nuri.routeId());
        assertEquals(63, nuri.stopSeq());
        assertEquals(2, nuri.vehicles().size());
        StopArrival.Vehicle first = nuri.vehicles().get(0);
        assertEquals("204000746", first.vehicleId());
        assertEquals("경기70바1969", first.plateNo());
        assertEquals(1379, first.arrivalSec());          // 13정거장 전 — 정류장당 90초였다면 1170초
        assertEquals(13, first.stopsBefore());
        assertEquals("성남시청", first.whereStopName());
        assertEquals("여유", first.congestion());
        assertNull(first.remainSeat());                   // 일반형(13)은 좌석이 0 으로 와도 쓰지 않는다
        assertEquals(2377, nuri.vehicles().get(1).arrivalSec());

        StopArrival r300 = list.get(1);
        assertEquals("206000003", r300.routeId());
        assertEquals(1, r300.vehicles().size());          // 두 번째 차는 빈 문자열 → 없음
        assertTrue(r300.vehicles().get(0).lowFloor());
    }

    @Test
    void 경기_좌석형_노선은_잔여좌석을_쓰고_초가_없으면_분으로_계산() throws Exception {
        StopArrival m4403 = GyeonggiBusClient.parseStationArrivals(OM.readTree(GG)).get(2);
        StopArrival.Vehicle v = m4403.vehicles().get(0);
        assertEquals(44, v.remainSeat());
        assertEquals(360, v.arrivalSec());                // predictTimeSec1 이 비어 있어 predictTime1(6분) × 60
        assertTrue(v.doubleDecker());                     // lowPlate 2 = 2층버스
        assertFalse(v.lowFloor());
        assertNull(v.congestion());
    }

    @Test
    void 경기_결과없음은_빈목록_오류코드는_예외() throws Exception {
        assertTrue(GyeonggiBusClient.parseStationArrivals(OM.readTree(
                "{\"response\":{\"msgHeader\":{\"resultCode\":4,\"resultMessage\":\"결과가 존재하지 않습니다.\"}}}")).isEmpty());
        ArrivalApiException e = assertThrows(ArrivalApiException.class, () -> GyeonggiBusClient.parseStationArrivals(OM.readTree(
                "{\"response\":{\"msgHeader\":{\"resultCode\":1,\"resultMessage\":\"시스템 에러가 발생하였습니다.\"}}}")));
        assertEquals(Reason.API_ERROR, e.getReason());
    }

    @Test
    void 서울_정류장_도착_초단위_값과_몇번째_전() throws Exception {
        List<StopArrival> list = SeoulBusClient.parseArrivals(OM.readTree(SEOUL_STATION));
        assertEquals(2, list.size());

        StopArrival r470 = list.get(0);
        assertEquals("100000001", r470.stopId());
        assertEquals("100100073", r470.routeId());
        assertEquals(62, r470.stopSeq());
        assertEquals(2, r470.vehicles().size());
        StopArrival.Vehicle first = r470.vehicles().get(0);
        assertEquals(337, first.arrivalSec());            // arrmsg "5분후[1번째 전]"
        assertEquals(1, first.stopsBefore());
        assertEquals("국가인권위.안중근활동터", first.whereStopName());
        assertEquals("113062120", first.vehicleId());
        assertNull(first.plateNo());
        assertEquals("여유", first.congestion());
        assertNull(first.remainSeat());
        assertTrue(first.lowFloor());
        assertEquals(4, r470.vehicles().get(1).stopsBefore());

        StopArrival r741 = list.get(1);
        assertEquals(1, r741.vehicles().size());          // vehId2 = 0 (출발대기) → 없음
        assertEquals(0, r741.vehicles().get(0).stopsBefore()); // 곧 도착
        assertEquals("혼잡", r741.vehicles().get(0).congestion());
    }

    @Test
    void 서울_노선_전체_도착_접근중인_차_없는_정류장과_고속도로_구간() throws Exception {
        List<StopArrival> list = SeoulBusClient.parseArrivals(OM.readTree(SEOUL_ROUTE));
        assertEquals(2, list.size());
        assertTrue(list.get(0).vehicles().isEmpty());

        StopArrival seocho = list.get(1);
        assertEquals("121000941", seocho.stopId());
        assertEquals(26, seocho.stopSeq());
        StopArrival.Vehicle v = seocho.vehicles().get(0);
        assertEquals(2, v.stopsBefore());
        assertEquals(526, v.arrivalSec());                // 2정거장 전인데 8분 46초 — 정류장당 90초였다면 180초
        assertEquals("서울74사2316", v.plateNo());
        assertNull(v.remainSeat());                       // 재차 구분·인원은 문서와 달라 좌석으로 쓰지 않는다
        assertEquals(554, seocho.vehicles().get(1).arrivalSec());
    }

    @Test
    void 서울_결과없음은_빈목록_오류코드는_예외() throws Exception {
        assertTrue(SeoulBusClient.parseArrivals(OM.readTree(
                "{\"msgHeader\":{\"headerCd\":\"4\",\"headerMsg\":\"결과가 없습니다.\"},\"msgBody\":{\"itemList\":null}}")).isEmpty());
        assertThrows(ArrivalApiException.class, () -> SeoulBusClient.parseArrivals(OM.readTree(
                "{\"msgHeader\":{\"headerCd\":\"1\",\"headerMsg\":\"시스템 오류가 발생하였습니다.\"}}")));
    }

    @Test
    void 실패_사유_분류_한도초과_미등록키_기타() {
        // 경기 한도 초과 (HTTP 429)
        assertEquals(Reason.QUOTA_EXCEEDED, ArrivalApiException.reasonOf(429,
                "{\"OpenAPI_ServiceResponse\":{\"cmmMsgHeader\":{\"errMsg\":\"LIMITED_NUMBER_OF_SERVICE_REQUESTS_EXCEEDS_ERROR\",\"returnReasonCode\":22}}}"));
        // 서울 한도 초과 (HTTP 401)
        assertEquals(Reason.QUOTA_EXCEEDED, ArrivalApiException.reasonOf(401,
                "{\"error\":\"Unauthorized\",\"message\":\"유효하지 않은 서비스키입니다: 서비스 요청제한 횟수 초과 에러\",\"status\":401}"));
        // 경기 미등록 키 (HTTP 403)
        assertEquals(Reason.KEY_NOT_REGISTERED, ArrivalApiException.reasonOf(403,
                "{\"OpenAPI_ServiceResponse\":{\"cmmMsgHeader\":{\"errMsg\":\"SERVICE_KEY_IS_NOT_REGISTERED_ERROR\",\"returnReasonCode\":\"30\"}}}"));
        // 서울 미등록 키 (HTTP 401)
        assertEquals(Reason.KEY_NOT_REGISTERED, ArrivalApiException.reasonOf(401,
                "{\"error\":\"Unauthorized\",\"message\":\"유효하지 않은 서비스키입니다: 등록되지 않은 서비스키\",\"status\":401}"));
        assertEquals(Reason.API_ERROR, ArrivalApiException.reasonOf(500, "Internal Server Error"));
        assertEquals(Reason.API_ERROR, ArrivalApiException.reasonOf(503, null));
    }
}
