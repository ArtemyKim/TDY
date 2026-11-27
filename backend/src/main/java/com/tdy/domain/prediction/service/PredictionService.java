package com.tdy.domain.prediction.service;

import java.io.InputStream;
import java.time.ZonedDateTime;
import java.util.List;

import org.springframework.core.io.ClassPathResource;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.tdy.domain.prediction.dto.PredictionAbout;

import org.springframework.stereotype.Service;

import com.tdy.domain.bus.dto.Arrival;
import com.tdy.domain.bus.dto.Bus;
import com.tdy.domain.bus.service.BusService;
import com.tdy.domain.holiday.service.HolidayService;
import com.tdy.domain.prediction.SeatPredictor;
import com.tdy.domain.prediction.dto.HourlyResponse;
import com.tdy.domain.prediction.dto.PredictionInput;
import com.tdy.domain.prediction.dto.PredictionResponse;
import com.tdy.domain.prediction.dto.PredictionResult;
import com.tdy.domain.route.dto.Route;
import com.tdy.domain.route.dto.RouteStop;
import com.tdy.domain.route.mapper.RouteMapper;
import com.tdy.global.common.TimeUtil;
import com.tdy.global.exception.BusinessException;
import com.tdy.global.exception.ErrorCode;

/**
 * 좌석 예측 서비스 (FR-05). 캐시의 현재 좌석/순번 + route_stops 의 목표 순번 + 시각/요일/공휴일로
 * PredictionInput 을 만들어 SeatPredictor 에 넘긴다.
 */
@Service
public class PredictionService {

    private final BusService busService;
    private final RouteMapper routeMapper;
    private final HolidayService holidayService;
    private final SeatPredictor predictor;
    private final ObjectMapper om;

    public PredictionService(BusService busService, RouteMapper routeMapper, HolidayService holidayService,
                             SeatPredictor predictor, ObjectMapper om) {
        this.busService = busService;
        this.routeMapper = routeMapper;
        this.holidayService = holidayService;
        this.predictor = predictor;
        this.om = om;
    }

    /** 예측 설명 (API.md §5 /predictions/about). resources/ml/model_meta.json + 고정 요인 목록 */
    public PredictionAbout about() {
        String trainedAt = null, type = null, notes = null;
        Double mae = null;
        try (InputStream in = new ClassPathResource("ml/model_meta.json").getInputStream()) {
            JsonNode n = om.readTree(in);
            trainedAt = n.path("trainedAt").isNull() || n.path("trainedAt").isMissingNode() ? null : n.path("trainedAt").asText(null);
            type = n.path("type").asText(null);
            notes = n.path("notes").asText(null);
            if (n.path("accuracy").hasNonNull("mae")) mae = n.path("accuracy").path("mae").asDouble();
        } catch (Exception e) {
            // 메타 파일이 없어도 설명 화면은 떠야 한다
        }
        List<String> factors = List.of(
                "현재 잔여 좌석 수 (공공데이터 실시간 값)",
                "목표 정류장까지 남은 정류장 수",
                "도착 예상 시각의 시간대 (출퇴근 피크 가중)",
                "요일·공휴일 여부",
                "노선 번호 (노선별 승차 패턴)");
        return new PredictionAbout(predictor.modelVersion(), trainedAt, factors, new PredictionAbout.Accuracy(mae), type, notes);
    }

    public PredictionResponse predict(String routeId, String vehicleId, String targetStopId) {
        Route route = routeMapper.findById(routeId);
        if (route == null) throw new BusinessException(ErrorCode.ROUTE_NOT_FOUND);
        RouteStop target = routeMapper.findStop(routeId, targetStopId);
        if (target == null) throw new BusinessException(ErrorCode.STOP_NOT_FOUND, "노선에 없는 정류장입니다.");
        Bus bus = busService.findBus(routeId, vehicleId)
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND, "운행 중인 차량을 찾을 수 없습니다: " + vehicleId));

        // 같은 노선의 다른 차량 위치 (앞차·뒤차 간격 계산용)
        List<Bus> buses = busService.stateOf(routeId).map(s -> s.buses()).orElse(List.of());

        ZonedDateTime now = TimeUtil.now();
        int currentSeq = bus.stopSeq() == null ? target.getSeq() : bus.stopSeq();
        // 도착 예상 시각의 시간대를 쓴다: 도착정보 API 가 이 차량의 도착 예정을 주면 그 시각, 없으면 지금 시각
        ZonedDateTime arrival = now;
        for (Arrival a : busService.arrivalsFor(routeId, targetStopId)) {
            if (vehicleId.equals(a.vehicleId()) && a.arrivalAt() != null) arrival = ZonedDateTime.parse(a.arrivalAt());
        }
        PredictionInput in = new PredictionInput(routeId, route.getNumber(), vehicleId, bus.remainSeat(),
                currentSeq, target.getSeq(), arrival.getHour(), arrival.getDayOfWeek().getValue(),
                holidayService.isHoliday(now.toLocalDate()),
                PredictionInput.aheadOf(buses, currentSeq), PredictionInput.behindOf(buses, currentSeq), bus.doubleDecker());
        PredictionResult r = predictor.predict(in);
        return new PredictionResponse(vehicleId, bus.remainSeat(), r.predictedSeat(), r.confidence(),
                r.modelVersion(), TimeUtil.iso(now));
    }

    public HourlyResponse hourly(String routeId, String stopId) {
        if (routeMapper.findById(routeId) == null) throw new BusinessException(ErrorCode.ROUTE_NOT_FOUND);
        return new HourlyResponse(routeId, stopId, predictor.modelVersion(), predictor.hourly(routeId, stopId));
    }
}
