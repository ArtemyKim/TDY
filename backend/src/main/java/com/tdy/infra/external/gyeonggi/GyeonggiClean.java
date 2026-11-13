package com.tdy.infra.external.gyeonggi;

/** 공공데이터 응답의 ID/차량번호 정리 — "0", "", "null" 은 없는 값으로 취급 (경기·서울 공통) */
public final class GyeonggiClean {
    private GyeonggiClean() {}
    public static String clean(String s) {
        return GyeonggiBusClient.cleanId(s);
    }
}
