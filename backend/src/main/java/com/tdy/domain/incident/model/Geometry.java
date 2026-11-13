package com.tdy.domain.incident.model;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.tdy.domain.route.dto.PathPoint;

/**
 * 이례상황의 범위 (API.md §8 Incident.geometry, FR-11).
 * type = POINT(점 + 반경) | LINE(꺾은선 + 반경) | POLYGON(다각형, 반경 없음)
 * DB 의 geom_json 은 [{"lat":..,"lng":..}, ...] 문자열이며 여기서 직접 (역)직렬화한다 (라이브러리 의존 없음).
 */
public class Geometry {
    private static final Pattern POINT = Pattern.compile(
            "\\{\\s*\"lat\"\\s*:\\s*(-?[0-9.]+)\\s*,\\s*\"lng\"\\s*:\\s*(-?[0-9.]+)\\s*\\}");

    private String type;
    private List<PathPoint> points;
    private Integer radiusM;

    public Geometry() {}

    public Geometry(String type, List<PathPoint> points, Integer radiusM) {
        this.type = type;
        this.points = points;
        this.radiusM = radiusM;
    }

    public static Geometry point(double lat, double lng, int radiusM) {
        return new Geometry("POINT", List.of(new PathPoint(lat, lng)), radiusM);
    }

    public static Geometry line(List<PathPoint> pts, int radiusM) {
        return new Geometry("LINE", pts, radiusM);
    }

    public static Geometry polygon(List<PathPoint> pts) {
        return new Geometry("POLYGON", pts, null);
    }

    /** geom_json 문자열 → 좌표 목록 (형식이 깨져 있으면 빈 목록) */
    public static List<PathPoint> parsePoints(String json) {
        List<PathPoint> out = new ArrayList<>();
        if (json == null) return out;
        Matcher m = POINT.matcher(json);
        while (m.find()) {
            try {
                out.add(new PathPoint(Double.parseDouble(m.group(1)), Double.parseDouble(m.group(2))));
            } catch (NumberFormatException ignore) { /* 잘못된 좌표는 건너뜀 */ }
        }
        return out;
    }

    /** 좌표 목록 → geom_json 문자열 */
    public static String toJson(List<PathPoint> pts) {
        StringBuilder sb = new StringBuilder("[");
        for (int i = 0; i < pts.size(); i++) {
            if (i > 0) sb.append(',');
            sb.append(String.format(Locale.ROOT, "{\"lat\":%.6f,\"lng\":%.6f}", pts.get(i).getLat(), pts.get(i).getLng()));
        }
        return sb.append(']').toString();
    }

    public String toJson() { return toJson(points == null ? List.of() : points); }

    /** 범위를 감싸는 사각형 [minLat, maxLat, minLng, maxLng] (반경 포함) */
    public double[] bbox() {
        double minLat = 90, maxLat = -90, minLng = 180, maxLng = -180;
        for (PathPoint p : points) {
            minLat = Math.min(minLat, p.getLat()); maxLat = Math.max(maxLat, p.getLat());
            minLng = Math.min(minLng, p.getLng()); maxLng = Math.max(maxLng, p.getLng());
        }
        double r = radiusM == null ? 0 : radiusM;
        double dLat = com.tdy.global.common.GeoUtil.latDelta(r);
        double dLng = com.tdy.global.common.GeoUtil.lngDelta((minLat + maxLat) / 2, r);
        return new double[] { minLat - dLat, maxLat + dLat, minLng - dLng, maxLng + dLng };
    }

    public String getType() { return type; }
    public void setType(String type) { this.type = type; }
    public List<PathPoint> getPoints() { return points == null ? List.of() : points; }
    public void setPoints(List<PathPoint> points) { this.points = points; }
    public Integer getRadiusM() { return radiusM; }
    public void setRadiusM(Integer radiusM) { this.radiusM = radiusM; }
}
