package com.tdy.domain.bus.dto;

import java.util.List;

/**
 * GET /stops/{stopId}/arrivals 응답 (API.md §3). NFR-02: updatedAt, stale 포함.
 */
public record StopArrivalsResponse(String stopId, List<Arrival> arrivals, String updatedAt, boolean stale) {
}
