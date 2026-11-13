package com.tdy.infra.external.mock;

import java.util.ArrayList;
import java.util.List;

import com.tdy.domain.stop.dto.Station;
import com.tdy.domain.stop.mapper.StationMapper;
import com.tdy.domain.subway.dto.SubwayArrival;
import com.tdy.domain.subway.dto.TrainPosition;
import com.tdy.infra.external.SubwayClient;

/**
 * MOCK 지하철 클라이언트. 역마다 상/하행 2건씩 도착 정보를, 호선마다 시드 역 위에 열차를 만들어 낸다.
 */
public class MockSubwayClient implements SubwayClient {

    private final StationMapper stationMapper;

    public MockSubwayClient(StationMapper stationMapper) {
        this.stationMapper = stationMapper;
    }

    @Override
    public List<SubwayArrival> fetchArrivals(String stationName) {
        List<Station> matches = stationMapper.findByName(stationName, 20);
        List<SubwayArrival> out = new ArrayList<>();
        long t = System.currentTimeMillis() / 1000;
        for (Station s : matches) {
            int base = (int) ((t + s.getStationId().hashCode()) % 300);
            if (base < 0) base += 300;
            // 호선별로 그럴듯한 종착역 이름을 붙인다
            String[] dest = destinations(s.getLine());
            out.add(new SubwayArrival(s.getLine(), "상행", dest[0], 60 + base, congestion(base)));
            out.add(new SubwayArrival(s.getLine(), "하행", dest[1], 120 + (base * 2) % 400, congestion(base * 3)));
        }
        return out;
    }

    private static String[] destinations(String line) {
        if (line == null) return new String[] { "상행 종착", "하행 종착" };
        return switch (line) {
            case "5호선" -> new String[] { "방화", "하남검단산" };
            case "2호선" -> new String[] { "내선순환", "외선순환" };
            case "9호선" -> new String[] { "개화", "중앙보훈병원" };
            case "1호선" -> new String[] { "소요산", "인천" };
            case "김포골드라인" -> new String[] { "양촌", "김포공항" };
            default -> new String[] { "상행 종착", "하행 종착" };
        };
    }

    private static String congestion(int seed) {
        int v = Math.floorMod(seed, 3);
        return v == 0 ? "여유" : v == 1 ? "보통" : "혼잡";
    }

    @Override
    public List<TrainPosition> fetchPositions(String line) {
        List<Station> stations = stationMapper.findByLine(line);
        List<TrainPosition> out = new ArrayList<>();
        int i = 0;
        for (Station s : stations) {
            out.add(new TrainPosition("M" + (3000 + i), s.getStationId(), s.getName(), s.getLat(), s.getLng(),
                    i % 2 == 0 ? "상행" : "하행"));
            i++;
        }
        return out;
    }
}
