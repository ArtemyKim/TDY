package com.tdy.infra.external.kakao;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.client.RestClient;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.tdy.global.config.TdyProperties;
import com.tdy.infra.external.GeocodeClient;

/**
 * 카카오 로컬 좌표 → 주소 변환 (GET https://dapi.kakao.com/v2/local/geo/coord2address.json?x=경도&y=위도). 헤더 Authorization: KakaoAK {REST 키}
 *   응답 documents[0] = { road_address: { address_name } | null, address: { address_name } } — 도로명 주소 우선, 없으면 지번 주소
 * 실패 시 null (서비스가 "위도,경도" 로 대체).
 */
public class KakaoGeocodeClient implements GeocodeClient {

    private static final Logger log = LoggerFactory.getLogger(KakaoGeocodeClient.class);
    private static final String URL = "https://dapi.kakao.com/v2/local/geo/coord2address.json";

    private final RestClient rest;
    private final ObjectMapper om;
    private final String key;

    public KakaoGeocodeClient(RestClient rest, ObjectMapper om, TdyProperties props) {
        this.rest = rest;
        this.om = om;
        this.key = props.getApi().getKakaoRestKey();
    }

    @Override
    public String reverse(double lat, double lng) {
        String url = URL + "?x=" + lng + "&y=" + lat;
        try {
            String res = rest.get().uri(url).header("Authorization", "KakaoAK " + key).retrieve().body(String.class);
            if (res == null || res.isBlank()) return null;
            JsonNode doc = om.readTree(res).path("documents").path(0);
            String road = doc.path("road_address").path("address_name").asText("");
            String address = road.isBlank() ? doc.path("address").path("address_name").asText("") : road;
            return address.isBlank() ? null : address;
        } catch (Exception e) {
            log.warn("카카오 좌표→주소 변환 실패: {}", e.toString());
            return null;
        }
    }
}
