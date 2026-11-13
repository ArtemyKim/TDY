package com.tdy.domain.subway.dto;

/**
 * 지하철 실시간 도착 한 건 (API.md §6): { line, direction("상행"|"하행"), destination, arrivalSec, congestion? }
 */
public record SubwayArrival(String line, String direction, String destination, Integer arrivalSec, String congestion) {
}
