package com.tdy.infra.external.tmap;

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
 * TMAP POI(장소) 검색 클라이언트. GET https://apis.openapi.sk.com/tmap/pois?searchKeyword=...  헤더 appKey.
 * 실패 시 빈 목록 (검색 화면이 멈추지 않도록).
 */
public class TmapPoiClient implements PoiClient {

    private static final Logger log = LoggerFactory.getLogger(TmapPoiClient.class);
    private static final String URL = "https://apis.openapi.sk.com/tmap/pois";

    private final RestClient rest;
    private final ObjectMapper om;
    private final String appKey;

    public TmapPoiClient(RestClient rest, ObjectMapper om, TdyProperties props) {
        this.rest = rest;
        this.om = om;
        this.appKey = props.getApi().getTmapKey();
    }

    @Override
    public List<Place> search(String keyword, Double lat, Double lng) {
        StringBuilder url = new StringBuilder(URL)
                .append("?version=1&count=10&reqCoordType=WGS84GEO&resCoordType=WGS84GEO")
                .append("&searchKeyword=").append(UriUtils.encodeQueryParam(keyword, "UTF-8"));
        if (lat != null && lng != null) {
            // radius 단위는 km. 예전에 radius=10 으로 두어서 "지도 중심 10km 안"만 검색됐다
            // (구로에서 보고 있으면 구로구청은 나오고 노원역은 안 나오던 원인).
            // radius=0 은 전국 범위 — 중심 좌표는 정확도가 같을 때 가까운 곳을 우선하는 데만 쓰인다.
            url.append("&centerLat=").append(lat).append("&centerLon=").append(lng).append("&radius=0");
        }
        try {
            String res = rest.get().uri(url.toString()).header("appKey", appKey).retrieve().body(String.class);
            // 검색 결과가 0건이면 TMAP 은 오류가 아니라 "204 No Content"(본문 없음)를 돌려준다.
            // 그대로 readTree(null) 하면 IllegalArgumentException("content is null") 이 나므로 빈 목록으로 처리.
            if (res == null || res.isBlank()) {
                log.debug("TMAP POI 검색 결과 없음: {}", keyword);
                return List.of();
            }
            JsonNode pois = om.readTree(res).path("searchPoiInfo").path("pois").path("poi");
            List<Place> out = new ArrayList<>();
            for (JsonNode p : pois) {
                String addr = String.join(" ", p.path("upperAddrName").asText(""), p.path("middleAddrName").asText(""),
                        p.path("roadName").asText(""), p.path("buildingNo1").asText("")).trim().replaceAll("\\s+", " ");
                out.add(new Place(p.path("name").asText(), addr,
                        p.path("frontLat").asDouble(p.path("noorLat").asDouble()),
                        p.path("frontLon").asDouble(p.path("noorLon").asDouble())));
            }
            return out;
        } catch (Exception e) {
            log.warn("TMAP POI 검색 실패: {}", e.toString());
            return List.of();
        }
    }
}
