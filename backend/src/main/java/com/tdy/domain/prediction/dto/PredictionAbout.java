package com.tdy.domain.prediction.dto;

import java.util.List;

/** GET /predictions/about 응답 (API.md §5): { modelVersion, trainedAt, factors:[...], accuracy:{mae} } */
public record PredictionAbout(String modelVersion, String trainedAt, List<String> factors, Accuracy accuracy, String type, String notes) {
    public record Accuracy(Double mae) {}
}
