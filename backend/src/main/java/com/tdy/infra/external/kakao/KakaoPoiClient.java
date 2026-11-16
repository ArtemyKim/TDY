package com.tdy.infra.external.kakao;

import java.net.URI;
import java.util.ArrayList;
import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.client.RestClient;
import org.springframework.web.util.UriUtils;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.tdy.domain.search.dto.Place;
import com.tdy.global.config.TdyProperties;
import com.tdy.infra.external.PoiClient;

/**
 * 카카오 로컬 키워드 장소 검색 (GET https://dapi.kakao.com/v2/local/search/keyword.json). 헤더 Authorization: KakaoAK {REST 키}
 *   query 검색어, size 최대 15. x(경도)·y(위도)를 주면 그 좌표를 기준으로 검색한다 (정확도순 정렬은 그대로)
 *   응답 documents[] = { place_name, road_address_name, address_name, x(경도), y(위도) }
 * 앱의 장소 검색(FR-02)과 SPATIC 집회 지명의 좌표 찾기(FR-11)에 쓴다. 경로 탐색과 같은 REST 키 (tdy.api.kakao-rest-key).
 * 실패 시 빈 목록 (검색 화면이 멈추지 않도록).
 */
public class KakaoPoiClient implements PoiClient {

    private static final Logger log = LoggerFactory.getLogger(KakaoPoiClient.class);
    private static final String URL = "https://dapi.kakao.com/v2/local/search/keyword.json";

    private final RestClient rest;
    private final ObjectMapper om;
    private final String key;

    public KakaoPoiClient(RestClient rest, ObjectMapper om, TdyProperties props) {
        this.rest = rest;
        this.om = om;
        this.key = props.getApi().getKakaoRestKey();
    }

    @Override
    public List<Place> search(String keyword, Double lat, Double lng) {
        StringBuilder url = new StringBuilder(URL).append("?size=15&query=").append(UriUtils.encodeQueryParam(keyword, "UTF-8"));
        if (lat != null && lng != null) url.append("&x=").append(lng).append("&y=").append(lat);
        try {
            // 이미 인코딩한 주소라 URI 객체로 넘긴다 — 문자열로 넘기면 RestClient 가 % 를 한 번 더 인코딩해 한글 검색어가 0건이 된다
            String res = rest.get().uri(URI.create(url.toString())).header("Authorization", "KakaoAK " + key).retrieve().body(String.class);
            List<Place> out = new ArrayList<>();
            if (res == null || res.isBlank()) return out;
            for (JsonNode d : om.readTree(res).path("documents")) {
                String road = d.path("road_address_name").asText("");
                out.add(new Place(d.path("place_name").asText(), road.isBlank() ? d.path("address_name").asText("") : road,
                        d.path("y").asDouble(), d.path("x").asDouble()));
            }
            return out;
        } catch (Exception e) {
            log.warn("카카오 장소 검색 실패: {}", e.toString());
            return List.of();
        }
    }
}
