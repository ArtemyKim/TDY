package com.tdy.infra.external;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.web.client.RestClient;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.tdy.domain.route.mapper.RouteMapper;
import com.tdy.domain.stop.mapper.StationMapper;
import com.tdy.domain.stop.mapper.StopMapper;
import com.tdy.global.config.TdyProperties;
import com.tdy.domain.transit.service.LegMatcher;
import com.tdy.infra.external.gyeonggi.GyeonggiBusClient;
import com.tdy.infra.external.kakao.KakaoGeocodeClient;
import com.tdy.infra.external.kakao.KakaoPoiClient;
import com.tdy.infra.external.kakao.KakaoTransitClient;
import com.tdy.infra.external.mock.MockArrivalClient;
import com.tdy.infra.external.mock.MockBusClient;
import com.tdy.infra.external.mock.MockGeocodeClient;
import com.tdy.infra.external.mock.MockPoiClient;
import com.tdy.infra.external.mock.MockWalkRouteClient;
import com.tdy.infra.external.kakao.KakaoWalkRouteClient;
import com.tdy.infra.external.mock.MockSubwayClient;
import com.tdy.infra.external.mock.MockTransitClient;
import com.tdy.infra.external.seoul.SeoulBusClient;
import com.tdy.infra.external.seoul.SeoulSubwayClient;
import com.tdy.infra.external.tmap.TmapGeocodeClient;
import com.tdy.infra.external.tmap.TmapPoiClient;
import com.tdy.infra.external.tmap.TmapTransitClient;

/**
 * 외부 클라이언트 빈 선택 (MOCK vs LIVE).
 * - 버스: GG_API_KEY, SEOUL_API_KEY 둘 다 비어 있으면 MockBusClient, 아니면 RegionBusClientRouter
 * - 지하철: SEOUL_SUBWAY_KEY 있으면 SeoulSubwayClient, 없으면 MockSubwayClient
 * - 경로탐색: tdy.transit.provider=kakao(기본) 이고 카카오 REST 키가 있으면 KakaoTransitClient, provider=tmap 이고 TMAP 키가 있으면 TMAP,
 *   둘 다 아니면 Mock (MockTransitClient 는 실패 시 폴백용으로 항상 빈으로 둔다)
 * - POI/역지오코딩: tdy.api.search-provider (kakao | tmap). 비면 카카오 REST 키가 있으면 카카오, 없으면 TMAP, 둘 다 없으면 Mock
 * /api/health 의 dataSource 는 버스 기준(MOCK | LIVE)으로 표시한다.
 */
@Configuration
public class ExternalClientConfig {

    private static final Logger log = LoggerFactory.getLogger(ExternalClientConfig.class);

    @Bean
    public BusClient busClient(TdyProperties props, RestClient externalRestClient, ObjectMapper om, RouteMapper routeMapper) {
        if (props.isMockMode()) {
            log.info("[데이터 소스] MOCK 모드 — 공공데이터 키 없음. 시드 노선을 시뮬레이션합니다.");
            return new MockBusClient(routeMapper);
        }
        GyeonggiBusClient gg = props.getApi().getGyeonggiKey().isBlank() ? null
                : new GyeonggiBusClient(externalRestClient, om, props, routeMapper);
        SeoulBusClient seoul = props.getApi().getSeoulKey().isBlank() ? null
                : new SeoulBusClient(externalRestClient, om, props);
        log.info("[데이터 소스] LIVE 모드 — 경기도:{} 서울:{}", gg != null, seoul != null);
        return new RegionBusClientRouter(gg, seoul);
    }

    /** 정류장 도착정보 — 버스와 같은 기준으로 MOCK / LIVE 를 고른다 */
    @Bean
    public ArrivalClient arrivalClient(TdyProperties props, RouteMapper routeMapper, BusClient busClient,
                                       GyeonggiBusClient gyeonggiBusClient, SeoulBusClient seoulBusClient) {
        if (props.isMockMode()) return new MockArrivalClient(routeMapper, busClient);
        return new RegionArrivalClient(props.getApi().getGyeonggiKey().isBlank() ? null : gyeonggiBusClient,
                props.getApi().getSeoulKey().isBlank() ? null : seoulBusClient);
    }

    /** 배치(RouteSyncJob)에서 직접 쓰기 위한 개별 클라이언트 빈. 키가 없으면 null 대신 빈이 없으므로 Optional 로 주입한다. */
    @Bean
    public GyeonggiBusClient gyeonggiBusClient(TdyProperties props, RestClient externalRestClient, ObjectMapper om, RouteMapper routeMapper) {
        return new GyeonggiBusClient(externalRestClient, om, props, routeMapper);
    }

    @Bean
    public SeoulBusClient seoulBusClient(TdyProperties props, RestClient externalRestClient, ObjectMapper om) {
        return new SeoulBusClient(externalRestClient, om, props);
    }

    @Bean
    public SubwayClient subwayClient(TdyProperties props, RestClient externalRestClient, ObjectMapper om, StationMapper stationMapper) {
        if (props.getApi().hasSeoulSubwayKey()) {
            return new SeoulSubwayClient(externalRestClient, om, props, stationMapper);
        }
        return new MockSubwayClient(stationMapper);
    }

    /** 주 경로탐색 클라이언트 (키 있으면 TMAP, 없으면 MOCK 과 같은 인스턴스) */
    @Bean
    @Primary
    public TransitClient transitClient(TdyProperties props, RestClient externalRestClient, ObjectMapper om,
                                       RouteMapper routeMapper, LegMatcher legMatcher,
                                       @Qualifier("mockTransitClient") TransitClient mockTransitClient) {
        if (props.getTransit().isKakao() && props.getApi().hasKakaoRestKey()) {
            log.info("[경로탐색] 카카오맵 REST API 사용");
            return new KakaoTransitClient(externalRestClient, om, props, legMatcher);
        }
        if (!props.getTransit().isKakao() && props.getApi().hasTmapKey()) {
            log.info("[경로탐색] TMAP 대중교통 API 사용");
            return new TmapTransitClient(externalRestClient, om, props, legMatcher);
        }
        log.info("[경로탐색] 키 없음 — MOCK 경로 (tdy.api.kakao-rest-key 를 채우면 카카오 경로)");
        return mockTransitClient;
    }

    /** MOCK 경로탐색 — TransitService 의 폴백. 실제 정류장 좌표/노선을 쓰기 위해 매퍼를 받는다 */
    @Bean
    public TransitClient mockTransitClient(StopMapper stopMapper, RouteMapper routeMapper) {
        return new MockTransitClient(stopMapper, routeMapper);
    }

    @Bean
    public GeocodeClient geocodeClient(TdyProperties props, RestClient externalRestClient, ObjectMapper om) {
        return switch (props.getApi().effectiveSearchProvider()) {
            case "kakao" -> new KakaoGeocodeClient(externalRestClient, om, props);
            case "tmap" -> new TmapGeocodeClient(externalRestClient, om, props);
            default -> new MockGeocodeClient();
        };
    }

    /** 장소 검색 — 앱 검색창과 SPATIC 집회 지명의 좌표 찾기가 같이 쓴다. 다른 회사 검색을 붙이려면 PoiClient 구현체를 만들고 여기에 분기를 추가 */
    @Bean
    public PoiClient poiClient(TdyProperties props, RestClient externalRestClient, ObjectMapper om) {
        String provider = props.getApi().effectiveSearchProvider();
        log.info("[장소 검색] {} (tdy.api.search-provider)", provider);
        return switch (provider) {
            case "kakao" -> new KakaoPoiClient(externalRestClient, om, props);
            case "tmap" -> new TmapPoiClient(externalRestClient, om, props);
            default -> new MockPoiClient();
        };
    }

    /** 행진 경유지를 보행로로 잇는 도보 경로 (SPATIC 이례상황, FR-11). 카카오 REST 키가 없으면 직선 대체 */
    @Bean
    public WalkRouteClient walkRouteClient(TdyProperties props, RestClient externalRestClient, ObjectMapper om) {
        if (props.getApi().hasKakaoRestKey()) return new KakaoWalkRouteClient(externalRestClient, om, props);
        log.info("[이례상황] 카카오 REST 키가 없어 행진 경로를 직선으로 그립니다 (tdy.api.kakao-rest-key)");
        return new MockWalkRouteClient();
    }
}
