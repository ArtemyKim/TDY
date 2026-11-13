package com.tdy.global.common;

import java.util.List;

import com.tdy.domain.route.dto.PathPoint;

/**
 * 좌표 계산 유틸.
 * - 두 좌표 사이 거리(m): 주변 정류장 검색(FR-01), 익명 메신저 100m 검증(API.md §12)
 * - 점↔선분 거리, 선분↔선분 거리, 다각형 내부 판정: 이례상황 영향 노선 계산(FR-11, IncidentImpactService)
 * 선분 계산은 수백 m~수 km 범위라 등장방형(equirectangular) 근사 평면으로 충분하다.
 */
public final class GeoUtil {

    private static final double EARTH_RADIUS_M = 6_371_000.0;

    private GeoUtil() {}

    /** 하버사인 공식으로 두 위경도 사이의 거리(m)를 계산한다. */
    public static double distanceM(double lat1, double lng1, double lat2, double lng2) {
        double dLat = Math.toRadians(lat2 - lat1);
        double dLng = Math.toRadians(lng2 - lng1);
        double a = Math.sin(dLat / 2) * Math.sin(dLat / 2)
                + Math.cos(Math.toRadians(lat1)) * Math.cos(Math.toRadians(lat2))
                * Math.sin(dLng / 2) * Math.sin(dLng / 2);
        double c = 2 * Math.atan2(Math.sqrt(a), Math.sqrt(1 - a));
        return EARTH_RADIUS_M * c;
    }

    /** 좌표 검색 시 사각형 범위를 먼저 DB 로 거르기 위한 위도 1도 ≈ 111km 환산 */
    public static double latDelta(double radiusM) {
        return radiusM / 111_000.0;
    }

    public static double lngDelta(double lat, double radiusM) {
        return radiusM / (111_000.0 * Math.cos(Math.toRadians(lat)));
    }

    // ---------- 평면 근사 (기준 위도에서 경도 1도의 길이를 보정) ----------

    private static double mPerLng(double refLat) {
        return 111_000.0 * Math.cos(Math.toRadians(refLat));
    }

    /**
     * 점 P 에서 선분 AB 까지의 최단 거리(m). 선분 밖으로 벗어나면 가까운 끝점까지의 거리.
     * (노선 구간이 이례상황 반경 안에 들어오는지 판단할 때 사용)
     */
    public static double pointToSegmentM(double pLat, double pLng, double aLat, double aLng, double bLat, double bLng) {
        double kx = mPerLng(pLat), ky = 111_000.0;
        double ax = (aLng - pLng) * kx, ay = (aLat - pLat) * ky;
        double bx = (bLng - pLng) * kx, by = (bLat - pLat) * ky;
        double dx = bx - ax, dy = by - ay;
        double len2 = dx * dx + dy * dy;
        double t = 0;
        if (len2 > 0) t = Math.max(0, Math.min(1, -(ax * dx + ay * dy) / len2));
        double cx = ax + t * dx, cy = ay + t * dy;
        return Math.sqrt(cx * cx + cy * cy);
    }

    /**
     * 두 선분 AB, CD 사이의 최단 거리(m). 서로 교차하면 0.
     * 네 끝점에서 상대 선분까지의 거리 중 최솟값으로 계산한다 (교차 판정 포함).
     */
    public static double segmentToSegmentM(double aLat, double aLng, double bLat, double bLng,
                                           double cLat, double cLng, double dLat, double dLng) {
        if (segmentsIntersect(aLat, aLng, bLat, bLng, cLat, cLng, dLat, dLng)) return 0;
        double m = pointToSegmentM(aLat, aLng, cLat, cLng, dLat, dLng);
        m = Math.min(m, pointToSegmentM(bLat, bLng, cLat, cLng, dLat, dLng));
        m = Math.min(m, pointToSegmentM(cLat, cLng, aLat, aLng, bLat, bLng));
        m = Math.min(m, pointToSegmentM(dLat, dLng, aLat, aLng, bLat, bLng));
        return m;
    }

    private static boolean segmentsIntersect(double aLat, double aLng, double bLat, double bLng,
                                             double cLat, double cLng, double dLat, double dLng) {
        double d1 = cross(cLng, cLat, dLng, dLat, aLng, aLat);
        double d2 = cross(cLng, cLat, dLng, dLat, bLng, bLat);
        double d3 = cross(aLng, aLat, bLng, bLat, cLng, cLat);
        double d4 = cross(aLng, aLat, bLng, bLat, dLng, dLat);
        return ((d1 > 0 && d2 < 0) || (d1 < 0 && d2 > 0)) && ((d3 > 0 && d4 < 0) || (d3 < 0 && d4 > 0));
    }

    private static double cross(double ox, double oy, double ax, double ay, double bx, double by) {
        return (ax - ox) * (by - oy) - (ay - oy) * (bx - ox);
    }

    /** 점이 다각형 안에 있는지 (ray casting). 다각형은 꼭짓점 목록, 마지막 점이 첫 점과 같지 않아도 된다. */
    public static boolean pointInPolygon(double lat, double lng, List<PathPoint> polygon) {
        if (polygon == null || polygon.size() < 3) return false;
        boolean inside = false;
        int n = polygon.size();
        for (int i = 0, j = n - 1; i < n; j = i++) {
            double yi = polygon.get(i).getLat(), xi = polygon.get(i).getLng();
            double yj = polygon.get(j).getLat(), xj = polygon.get(j).getLng();
            boolean crosses = (yi > lat) != (yj > lat);
            if (crosses) {
                double xAt = (xj - xi) * (lat - yi) / (yj - yi) + xi;
                if (lng < xAt) inside = !inside;
            }
        }
        return inside;
    }

    /** 버퍼 꼭짓점·끝 호(弧)의 분할 각도 (도). 작을수록 둥글고 점이 많아진다 */
    private static final double ARC_STEP_DEG = 10;

    /**
     * 선(폴리라인) 버퍼 — GIS 의 round-join/round-cap 버퍼 폴리곤. 영향 범위를 "원을 여러 개 붙인 매끄러운 띠" 로 그리기 위해 쓴다.
     * 방법: 선을 기준점 중심의 평면(미터)으로 옮긴 뒤 왼쪽 가장자리를 앞으로(꼭짓점마다 호), 끝 반원, 오른쪽 가장자리를 뒤로, 시작 반원 순으로
     * 테두리 점을 만들고, 그중 **선까지의 거리가 반경보다 작은 점(안쪽으로 꺾인 꼭짓점에서 생기는 고리)** 을 버린다.
     * 남는 점은 모두 선에서 정확히 반경 거리에 있어 자기 교차가 없는 단순 폴리곤이 된다 (nonzero/evenodd 어느 채우기 규칙에서도 같은 모양).
     * 같은 점이 연달아 있으면(길이 0 구간) 건너뛴다. 점이 1개면 원.
     */
    public static List<PathPoint> bufferLine(List<PathPoint> line, double radiusM) {
        List<PathPoint> pts = new java.util.ArrayList<>();
        for (PathPoint p : line) {
            if (pts.isEmpty() || distanceM(pts.get(pts.size() - 1).getLat(), pts.get(pts.size() - 1).getLng(), p.getLat(), p.getLng()) > 1) pts.add(p);
        }
        if (pts.isEmpty()) return List.of();
        double lat0 = pts.get(0).getLat(), lng0 = pts.get(0).getLng();
        double kx = 111_320.0 * Math.cos(Math.toRadians(lat0)), ky = 111_320.0; // 1도 → m
        int n = pts.size();
        double[] x = new double[n], y = new double[n];
        for (int i = 0; i < n; i++) { x[i] = (pts.get(i).getLng() - lng0) * kx; y[i] = (pts.get(i).getLat() - lat0) * ky; }
        List<double[]> ring = new java.util.ArrayList<>();
        if (n == 1) {
            arc(ring, x[0], y[0], radiusM, 0, 360);
        } else {
            double[] ang = new double[n - 1];
            for (int i = 0; i < n - 1; i++) ang[i] = Math.toDegrees(Math.atan2(y[i + 1] - y[i], x[i + 1] - x[i]));
            ring.add(offset(x[0], y[0], radiusM, ang[0] + 90));
            for (int i = 1; i < n - 1; i++) arc(ring, x[i], y[i], radiusM, ang[i - 1] + 90, ang[i] + 90);   // 왼쪽 가장자리
            arc(ring, x[n - 1], y[n - 1], radiusM, ang[n - 2] + 90, ang[n - 2] - 90);                        // 끝 반원
            for (int i = n - 2; i >= 1; i--) arc(ring, x[i], y[i], radiusM, ang[i] - 90, ang[i - 1] - 90);  // 오른쪽 가장자리 (뒤로)
            ring.add(offset(x[0], y[0], radiusM, ang[0] - 90));
            arc(ring, x[0], y[0], radiusM, ang[0] - 90, ang[0] - 270);                                        // 시작 반원
            // 안쪽 고리 제거: 선까지의 거리가 반경보다 작은 점
            List<double[]> kept = new java.util.ArrayList<>(ring.size());
            for (double[] q : ring) if (distToPolyline(q, x, y) >= radiusM - 0.5) kept.add(q);
            ring = kept;
        }
        List<PathPoint> out = new java.util.ArrayList<>(ring.size());
        for (double[] q : ring) out.add(new PathPoint(lat0 + q[1] / ky, lng0 + q[0] / kx));
        return out;
    }

    /** 평면 좌표에서 점 → 폴리라인 최단 거리 */
    private static double distToPolyline(double[] p, double[] x, double[] y) {
        double best = Double.MAX_VALUE;
        for (int i = 0; i < x.length - 1; i++) {
            double dx = x[i + 1] - x[i], dy = y[i + 1] - y[i];
            double len2 = dx * dx + dy * dy;
            double t = len2 == 0 ? 0 : Math.max(0, Math.min(1, ((p[0] - x[i]) * dx + (p[1] - y[i]) * dy) / len2));
            double ex = x[i] + t * dx - p[0], ey = y[i] + t * dy - p[1];
            best = Math.min(best, Math.sqrt(ex * ex + ey * ey));
        }
        return best;
    }

    private static double[] offset(double cx, double cy, double r, double deg) {
        double a = Math.toRadians(deg);
        return new double[]{cx + r * Math.cos(a), cy + r * Math.sin(a)};
    }

    /** 중심 (cx,cy) 반지름 r 로 fromDeg → toDeg 까지 짧은 쪽으로 도는 호의 점들 (양 끝 포함) */
    private static void arc(List<double[]> ring, double cx, double cy, double r, double fromDeg, double toDeg) {
        double d = toDeg - fromDeg;
        while (d > 180) d -= 360;
        while (d < -180) d += 360;
        if (fromDeg == 0 && toDeg == 360) d = 360; // 완전한 원
        int steps = Math.max(1, (int) Math.ceil(Math.abs(d) / ARC_STEP_DEG));
        for (int k = 0; k <= steps; k++) ring.add(offset(cx, cy, r, fromDeg + d * k / steps));
    }
}
