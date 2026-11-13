package com.tdy.infra.external.mock;

import java.util.List;

import com.tdy.domain.route.dto.PathPoint;
import com.tdy.infra.external.WalkRouteClient;

/** 카카오 키가 없을 때: 빈 목록 → 호출 쪽이 경유지를 직선으로 잇는다 */
public class MockWalkRouteClient implements WalkRouteClient {
    @Override
    public List<PathPoint> route(List<PathPoint> waypoints) { return List.of(); }
}
