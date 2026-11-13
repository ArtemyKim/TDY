package com.tdy.global.common;

import java.util.LinkedHashMap;
import java.util.Map;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import com.tdy.domain.incident.mapper.IncidentMapper;
import com.tdy.domain.prediction.SeatPredictor;
import com.tdy.domain.route.mapper.RouteMapper;
import com.tdy.domain.stop.mapper.StopMapper;
import com.tdy.global.config.TdyProperties;
import com.tdy.infra.external.TransitClient;
import com.tdy.infra.push.WebPushSender;

/**
 * 상태 확인 API (API.md §0): GET /api/health
 * { status, dataSource: MOCK|LIVE, push: LOG_ONLY|ENABLED, transit: KAKAO|TMAP|MOCK (실제 쓰는 경로 제공자), modelVersion,
 *   catalog: { routes, stops, routeStops, incidents }, serverTime }
 */
@RestController
public class HealthController {

    private final TdyProperties props;
    private final SeatPredictor predictor;
    private final WebPushSender pushSender;
    private final RouteMapper routeMapper;
    private final StopMapper stopMapper;
    private final IncidentMapper incidentMapper;
    private final TransitClient transitClient;

    public HealthController(TdyProperties props, SeatPredictor predictor, WebPushSender pushSender,
                            RouteMapper routeMapper, StopMapper stopMapper, IncidentMapper incidentMapper,
                            @Qualifier("transitClient") TransitClient transitClient) {
        this.transitClient = transitClient;
        this.routeMapper = routeMapper;
        this.stopMapper = stopMapper;
        this.incidentMapper = incidentMapper;
        this.props = props;
        this.predictor = predictor;
        this.pushSender = pushSender;
    }

    @GetMapping("/api/health")
    public Map<String, Object> health() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("status", "UP");
        m.put("dataSource", props.isMockMode() ? "MOCK" : "LIVE");
        m.put("modelVersion", predictor.modelVersion());
        m.put("serverTime", TimeUtil.iso(TimeUtil.now()));
        m.put("push", pushSender.mode());
        m.put("transit", transitClient.sourceName());
        m.put("subway", props.getApi().hasSeoulSubwayKey() ? "LIVE" : "MOCK");
        // 마스터 데이터 적재 현황 (노선 3,755 / 정류장 54,094 / 순서 228,688 이면 정상)
        Map<String, Object> catalog = new LinkedHashMap<>();
        catalog.put("routes", routeMapper.countAll());
        catalog.put("stops", stopMapper.countAll());
        catalog.put("routeStops", routeMapper.countAllRouteStops());
        // 지금 진행 중이거나 오늘 예정된 이례상황 수
        catalog.put("incidents", incidentMapper.countActive(java.time.OffsetDateTime.now()));
        m.put("catalog", catalog);
        return m;
    }
}
