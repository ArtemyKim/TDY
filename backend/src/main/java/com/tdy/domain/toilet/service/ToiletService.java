package com.tdy.domain.toilet.service;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import org.springframework.stereotype.Service;

import com.tdy.domain.toilet.dto.Toilet;
import com.tdy.domain.toilet.mapper.ToiletMapper;
import com.tdy.global.common.GeoUtil;

/**
 * 정류장 근처 화장실 조회 — 지도 화면 범위(중심 + 반경) 안을 거리순으로. StopService.nearby 와 같은 방식.
 */
@Service
public class ToiletService {

    private final ToiletMapper toiletMapper;

    public ToiletService(ToiletMapper toiletMapper) {
        this.toiletMapper = toiletMapper;
    }

    public List<Toilet> nearby(double lat, double lng, int radiusM) {
        double dLat = GeoUtil.latDelta(radiusM);
        double dLng = GeoUtil.lngDelta(lat, radiusM);
        List<Toilet> result = new ArrayList<>();
        for (Toilet t : toiletMapper.findInBox(lat - dLat, lat + dLat, lng - dLng, lng + dLng)) {
            double d = GeoUtil.distanceM(lat, lng, t.getLat(), t.getLng());
            if (d <= radiusM) {
                t.setDistanceM((int) Math.round(d));
                result.add(t);
            }
        }
        result.sort(Comparator.comparing(Toilet::getDistanceM));
        // 정류장과 같은 이유(지도 마커 성능)로 가까운 400개까지만
        if (result.size() > 400) result = new ArrayList<>(result.subList(0, 400));
        return result;
    }
}
