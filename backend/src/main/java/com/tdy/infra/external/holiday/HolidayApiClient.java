package com.tdy.infra.external.holiday;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.tdy.domain.holiday.dto.Holiday;
import com.tdy.global.config.TdyProperties;

/**
 * 공휴일 API 클라이언트 (공공데이터포털 특일정보, 경기도 키와 같은 data.go.kr 키를 쓴다).
 * GET https://apis.data.go.kr/B090041/openapi/service/SpcdeInfoService/getRestDeInfo?solYear=2026&solMonth=01&_type=json
 */
@Component
public class HolidayApiClient {

    private static final Logger log = LoggerFactory.getLogger(HolidayApiClient.class);
    private static final String URL = "https://apis.data.go.kr/B090041/openapi/service/SpcdeInfoService/getRestDeInfo";

    private final RestClient rest;
    private final ObjectMapper om;
    private final TdyProperties props;

    public HolidayApiClient(RestClient externalRestClient, ObjectMapper om, TdyProperties props) {
        this.rest = externalRestClient;
        this.om = om;
        this.props = props;
    }

    /** 해당 연도의 공휴일 목록. 월별로 12회 호출. */
    public List<Holiday> fetchYear(int year) {
        List<Holiday> out = new ArrayList<>();
        for (int m = 1; m <= 12; m++) {
            String url = URL + "?serviceKey=" + props.getApi().getGyeonggiKey() + "&solYear=" + year
                    + "&solMonth=" + String.format("%02d", m) + "&_type=json&numOfRows=50";
            try {
                JsonNode items = om.readTree(rest.get().uri(url).retrieve().body(String.class))
                        .path("response").path("body").path("items").path("item");
                for (JsonNode n : asList(items)) {
                    if (!"Y".equals(n.path("isHoliday").asText("Y"))) continue;
                    LocalDate d = LocalDate.parse(n.path("locdate").asText(), DateTimeFormatter.BASIC_ISO_DATE);
                    out.add(new Holiday(d, n.path("dateName").asText()));
                }
            } catch (Exception e) {
                log.warn("공휴일 API 호출 실패 {}-{}: {}", year, m, e.toString());
            }
        }
        return out;
    }

    /** 단건이면 객체, 여러 건이면 배열로 오는 응답을 항상 목록으로 */
    private static List<JsonNode> asList(JsonNode items) {
        List<JsonNode> list = new ArrayList<>();
        if (items == null || items.isMissingNode() || items.isNull()) return list;
        if (items.isArray()) items.forEach(list::add); else list.add(items);
        return list;
    }
}
