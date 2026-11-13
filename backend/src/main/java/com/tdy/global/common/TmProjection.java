package com.tdy.global.common;

/**
 * 한국 TM 평면좌표(미터) → 위도·경도(WGS84) 변환. 외부 라이브러리 없이 계산한다 (Snyder 역변환식, 서울 범위 오차 1mm 미만).
 *  - EPSG:5181  GRS80 중부원점 (가산 200000, 500000) — 카카오·서울시 TOPIS 돌발정보(grs80tm_x/y)가 쓰는 좌표
 *  - EPSG:5186  GRS80 중부원점 (가산 200000, 600000) — 국토지리정보원 표준
 * GRS80 과 WGS84 타원체는 실무상 같다고 보고 그대로 쓴다.
 */
public final class TmProjection {

    private static final double A = 6378137.0;
    private static final double F = 1 / 298.257222101;
    private static final double E2 = F * (2 - F);
    private static final double EP2 = E2 / (1 - E2);
    private static final double K0 = 1.0;
    private static final double LAT0 = Math.toRadians(38.0);
    private static final double LON0 = Math.toRadians(127.0);
    private static final double FE = 200000.0;

    private TmProjection() {}

    /** EPSG 를 모를 때: 서울·수도권 북쪽 좌표값으로 5181(약 40만~50만)과 5186(약 50만~60만)을 구분 */
    public static int guessEpsg(double y) {
        return y >= 520000 ? 5186 : 5181;
    }

    /** @return {lat, lng} (도) */
    public static double[] toLatLng(double x, double y, int epsg) {
        double fn = switch (epsg) {
            case 5181 -> 500000.0;
            case 5186 -> 600000.0;
            default -> throw new IllegalArgumentException("지원하지 않는 EPSG: " + epsg);
        };
        double e4 = E2 * E2, e6 = e4 * E2;
        double m = meridian(LAT0) + (y - fn) / K0;
        double mu = m / (A * (1 - E2 / 4 - 3 * e4 / 64 - 5 * e6 / 256));
        double e1 = (1 - Math.sqrt(1 - E2)) / (1 + Math.sqrt(1 - E2));
        double phi1 = mu
                + (3 * e1 / 2 - 27 * Math.pow(e1, 3) / 32) * Math.sin(2 * mu)
                + (21 * e1 * e1 / 16 - 55 * Math.pow(e1, 4) / 32) * Math.sin(4 * mu)
                + (151 * Math.pow(e1, 3) / 96) * Math.sin(6 * mu)
                + (1097 * Math.pow(e1, 4) / 512) * Math.sin(8 * mu);
        double sin = Math.sin(phi1), cos = Math.cos(phi1), tan = Math.tan(phi1);
        double c1 = EP2 * cos * cos;
        double t1 = tan * tan;
        double w = 1 - E2 * sin * sin;
        double n1 = A / Math.sqrt(w);
        double r1 = A * (1 - E2) / Math.pow(w, 1.5);
        double d = (x - FE) / (n1 * K0);
        double lat = phi1 - (n1 * tan / r1) * (d * d / 2
                - (5 + 3 * t1 + 10 * c1 - 4 * c1 * c1 - 9 * EP2) * Math.pow(d, 4) / 24
                + (61 + 90 * t1 + 298 * c1 + 45 * t1 * t1 - 252 * EP2 - 3 * c1 * c1) * Math.pow(d, 6) / 720);
        double lon = LON0 + (d - (1 + 2 * t1 + c1) * Math.pow(d, 3) / 6
                + (5 - 2 * c1 + 28 * t1 - 3 * c1 * c1 + 8 * EP2 + 24 * t1 * t1) * Math.pow(d, 5) / 120) / cos;
        return new double[] { Math.toDegrees(lat), Math.toDegrees(lon) };
    }

    private static double meridian(double phi) {
        double e4 = E2 * E2, e6 = e4 * E2;
        return A * ((1 - E2 / 4 - 3 * e4 / 64 - 5 * e6 / 256) * phi
                - (3 * E2 / 8 + 3 * e4 / 32 + 45 * e6 / 1024) * Math.sin(2 * phi)
                + (15 * e4 / 256 + 45 * e6 / 1024) * Math.sin(4 * phi)
                - (35 * e6 / 3072) * Math.sin(6 * phi));
    }
}
