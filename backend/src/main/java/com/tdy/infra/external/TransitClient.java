package com.tdy.infra.external;

import java.util.List;

import com.tdy.domain.transit.dto.Itinerary;

/**
 * 대중교통 경로탐색 클라이언트 인터페이스 (EI-08 TMAP). MOCK/LIVE 구현체가 있다.
 */
public interface TransitClient {

    /** 출발/도착 좌표(+이름)로 경로 목록. 실패하면 RuntimeException (TransitService 가 MOCK 으로 폴백) */
    List<Itinerary> searchRoutes(double startLat, double startLng, String startName,
                                 double endLat, double endLng, String endName, String departAt);

    /** 응답의 source 값 ("TMAP" | "MOCK") */
    String sourceName();
}
