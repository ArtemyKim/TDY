package com.tdy.infra.external;

import java.util.List;

import com.tdy.domain.bus.dto.StopArrival;
import com.tdy.domain.stop.dto.Stop;
import com.tdy.infra.external.gyeonggi.GyeonggiBusClient;
import com.tdy.infra.external.seoul.SeoulBusClient;

/**
 * LIVE 모드 ArrivalClient. 정류장의 region(GG | SEOUL)에 따라 경기도/서울 도착정보 API 로 분기한다.
 * 서울은 정류소번호(arsId)로 조회하므로 번호가 없는 정류장(가상 정류장)은 빈 목록 — 호출 실패가 아니라 "도착 정보 없음".
 */
public class RegionArrivalClient implements ArrivalClient {

    private final GyeonggiBusClient gyeonggi; // null 이면 키 없음
    private final SeoulBusClient seoul;       // null 이면 키 없음

    public RegionArrivalClient(GyeonggiBusClient gyeonggi, SeoulBusClient seoul) {
        this.gyeonggi = gyeonggi;
        this.seoul = seoul;
    }

    @Override
    public List<StopArrival> fetchStopArrivals(Stop stop) {
        if ("SEOUL".equalsIgnoreCase(stop.getRegion())) {
            if (seoul == null) throw new ArrivalApiException(ArrivalApiException.Reason.KEY_NOT_REGISTERED, "SEOUL_API_KEY 가 설정되지 않았습니다.", null);
            if (stop.getStopNumber() == null || stop.getStopNumber().isBlank()) return List.of();
            return seoul.fetchStationArrivals(stop.getStopNumber());
        }
        if (gyeonggi == null) throw new ArrivalApiException(ArrivalApiException.Reason.KEY_NOT_REGISTERED, "GG_API_KEY 가 설정되지 않았습니다.", null);
        return gyeonggi.fetchStationArrivals(stop.getStopId());
    }
}
