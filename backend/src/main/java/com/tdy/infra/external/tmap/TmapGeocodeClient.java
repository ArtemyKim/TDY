package com.tdy.infra.external.tmap;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.client.RestClient;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.tdy.global.config.TdyProperties;
import com.tdy.infra.external.GeocodeClient;

/**
 * TMAP 역지오코딩 클라이언트. GET https://apis.openapi.sk.com/tmap/geo/reversegeocoding?version=1&lat=&lon=&coordType=WGS84GEO&addressType=A10
 * 응답 addressInfo.fullAddress (도로명 우선). 실패 시 null (서비스가 "위도,경도" 로 대체).
 */
public class TmapGeocodeClient implements GeocodeClient {

    private static final Logger log = LoggerFactory.getLogger(TmapGeocodeClient.class);
    private static final String URL = "https://apis.openapi.sk.com/tmap/geo/reversegeocoding";

    private final RestClient rest;
    private final ObjectMapper om;
    private final String appKey;

    public TmapGeocodeClient(RestClient rest, ObjectMapper om, TdyProperties props) {
        this.rest = rest;
        this.om = om;
        this.appKey = props.getApi().getTmapKey();
    }

    @Override
    public String reverse(double lat, double lng) {
        String url = URL + "?version=1&coordType=WGS84GEO&addressType=A10&lat=" + lat + "&lon=" + lng;
        try {
            String res = rest.get().uri(url).header("appKey", appKey).retrieve().body(String.class);
            if (res == null || res.isBlank()) return null;
            JsonNode info = om.readTree(res).path("addressInfo");
            String full = info.path("fullAddress").asText(null);
            if (full == null || full.isBlank()) {
                full = String.join(" ", info.path("city_do").asText(""), info.path("gu_gun").asText(""),
                        info.path("roadName").asText(""), info.path("buildingIndex").asText("")).trim().replaceAll("\\s+", " ");
            }
            return full == null || full.isBlank() ? null : full;
        } catch (Exception e) {
            log.warn("TMAP 역지오코딩 실패: {}", e.toString());
            return null;
        }
    }
}
