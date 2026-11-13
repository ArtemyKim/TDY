package com.tdy.domain.stop.dto;

import java.util.List;

import com.tdy.domain.route.dto.Route;

/**
 * StopDetail = Stop + { routes: Route[], subway: Station|null } (API.md §3).
 * subway: 같은 이름(앞 2글자 이상 포함)의 지하철역이 150m 안에 있으면 그 역.
 */
public class StopDetail extends Stop {
    private List<Route> routes;
    private Station subway;

    public static StopDetail of(Stop s, List<Route> routes, Station subway) {
        StopDetail d = new StopDetail();
        d.copyFrom(s);
        d.routes = routes;
        d.subway = subway;
        return d;
    }

    public List<Route> getRoutes() { return routes; }
    public void setRoutes(List<Route> routes) { this.routes = routes; }
    public Station getSubway() { return subway; }
    public void setSubway(Station subway) { this.subway = subway; }
}
