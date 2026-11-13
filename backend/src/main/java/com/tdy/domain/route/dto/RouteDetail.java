package com.tdy.domain.route.dto;

import java.util.List;

/**
 * RouteDetail = Route + { stops: RouteStop[], runningBuses } (API.md §4). Route 의 필드를 그대로 펼쳐서 내려준다.
 * runningBuses 는 실시간 캐시의 현재 운행 대수.
 */
public class RouteDetail extends Route {
    private List<RouteStop> stops;
    private int runningBuses;

    public static RouteDetail of(Route r, List<RouteStop> stops, int runningBuses) {
        RouteDetail d = new RouteDetail();
        d.setRouteId(r.getRouteId());
        d.setNumber(r.getNumber());
        d.setRegion(r.getRegion());
        d.setType(r.getType());
        d.setOrigin(r.getOrigin());
        d.setDestination(r.getDestination());
        d.setIsExpress(r.getIsExpress());
        d.setHeadwayMin(r.getHeadwayMin());
        d.setFirstBus(r.getFirstBus());
        d.setLastBus(r.getLastBus());
        d.setSyncedAt(r.getSyncedAt());
        d.stops = stops;
        d.runningBuses = runningBuses;
        return d;
    }

    public int getRunningBuses() { return runningBuses; }
    public void setRunningBuses(int runningBuses) { this.runningBuses = runningBuses; }

    public List<RouteStop> getStops() { return stops; }
    public void setStops(List<RouteStop> stops) { this.stops = stops; }
}
