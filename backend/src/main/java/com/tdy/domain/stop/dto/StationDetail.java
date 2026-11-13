package com.tdy.domain.stop.dto;

import java.util.List;

/** StationDetail = Station + { nearbyStops: Stop[] } (API.md §6). 역 반경 300m 정류장. */
public class StationDetail extends Station {
    private List<Stop> nearbyStops;

    public static StationDetail of(Station s, List<Stop> nearbyStops) {
        StationDetail d = new StationDetail();
        d.copyFrom(s);
        d.nearbyStops = nearbyStops;
        return d;
    }

    public List<Stop> getNearbyStops() { return nearbyStops; }
    public void setNearbyStops(List<Stop> nearbyStops) { this.nearbyStops = nearbyStops; }
}
