package com.tdy.global.common;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.Locale;

/**
 * 시간 유틸. 서비스 전체가 Asia/Seoul 기준으로 동작한다 (API.md 상단 규칙).
 * - API 응답의 시각은 ISO-8601 (+09:00) 문자열, 시각만 있는 값은 HH:mm.
 */
public final class TimeUtil {

    public static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");
    public static final DateTimeFormatter HHMM = DateTimeFormatter.ofPattern("HH:mm");

    private TimeUtil() {}

    public static ZonedDateTime now() {
        return ZonedDateTime.now(SEOUL);
    }

    public static LocalDate today() {
        return LocalDate.now(SEOUL);
    }

    /** ZonedDateTime → "2026-10-20T08:55:00+09:00" */
    public static String iso(ZonedDateTime t) {
        if (t == null) return null;
        return t.withZoneSameInstant(SEOUL).truncatedTo(ChronoUnit.SECONDS).toOffsetDateTime()
                .format(DateTimeFormatter.ISO_OFFSET_DATE_TIME);
    }

    public static String iso(OffsetDateTime t) {
        if (t == null) return null;
        return iso(t.atZoneSameInstant(SEOUL));
    }

    /** "HH:mm" 문자열 → LocalTime (잘못된 값이면 null) */
    public static LocalTime parseHHmm(String s) {
        if (s == null || s.isBlank()) return null;
        try {
            return LocalTime.parse(s.trim(), HHMM);
        } catch (Exception e) {
            return null;
        }
    }

    /** 오늘 날짜 + HH:mm → 서울 시각 */
    public static ZonedDateTime todayAt(String hhmm) {
        LocalTime t = parseHHmm(hhmm);
        if (t == null) return null;
        return ZonedDateTime.of(today(), t, SEOUL);
    }

    /** DayOfWeek → "MON" 처럼 루틴 days 컬럼 형식으로 */
    public static String dayCode(DayOfWeek d) {
        return d.getDisplayName(java.time.format.TextStyle.SHORT, Locale.ENGLISH).toUpperCase(Locale.ENGLISH);
    }
}
