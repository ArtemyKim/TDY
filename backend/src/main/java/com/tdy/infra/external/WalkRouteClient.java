package com.tdy.infra.external;

import java.util.List;

import com.tdy.domain.route.dto.PathPoint;

/**
 * 보행 경로 클라이언트: 경유지 좌표 목록(2개 이상) → 실제 보행로를 따라가는 꼭짓점 목록.
 * 행진 경유지(의사당역 → 마포대교 → 공덕역 …)를 직선이 아니라 도로를 따라 잇는 데 쓴다 (FR-11).
 * 실패하거나 키가 없으면 빈 목록 — 호출 쪽이 직선으로 대체한다.
 */
public interface WalkRouteClient {
    List<PathPoint> route(List<PathPoint> waypoints);
}
