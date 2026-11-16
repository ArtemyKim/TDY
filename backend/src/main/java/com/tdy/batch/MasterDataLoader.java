package com.tdy.batch;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.sql.PreparedStatement;
import java.sql.Timestamp;
import java.sql.Types;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.core.annotation.Order;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import com.tdy.global.config.TdyProperties;

/**
 * 마스터 데이터 적재기 (FR-02, FR-03 기반 데이터).
 *
 * 서버가 뜨면 resources/db/data/ 의 CSV 3개를 PostgreSQL 에 넣는다.
 *   stops.csv        정류장 54,094개 (서울·경기, 좌표·정류장번호)
 *   routes.csv       노선 3,755개 (서울 718 + 경기 3,037: 번호·유형·기점·종점·배차)
 *   route_stops.csv  노선별 정류장 순서 228,688행 (경기는 상행/하행·누적거리 포함)
 *   toilets.csv      정류장 300m 안 공중·개방화장실 13,388개 (서울·경기) — 통째로 지우고 다시 넣는다
 *
 * - 파일의 SHA-256 을 master_data_loads 에 기록해 두고, 같은 파일이면 다시 넣지 않는다 (재시작 무해).
 * - 파일이 바뀌면(데이터 갱신) 해당 테이블을 upsert 로 덮어쓴다. route_stops 는 노선 단위로 지우고 다시 넣는다.
 * - JdbcTemplate batch 로 넣어 전체 30만 행에 수 초~수십 초 걸린다. 로그에 진행 상황이 찍힌다.
 * - 데모 계정/루틴/이례상황/메신저 글은 DemoDataInitializer(@Order 2)가 이 로더 다음에 만든다.
 *
 * 데이터 출처·갱신 방법: tools/data-collector/README.md
 * 이 로더가 있으므로 검색·정류장 순서는 DB 만 보고, 공공데이터 API 는 실시간 위치·도착정보에만 쓴다.
 */
@Component
public class MasterDataLoader {

    private static final Logger log = LoggerFactory.getLogger(MasterDataLoader.class);
    private static final int BATCH = 2000;

    private final JdbcTemplate jdbc;
    private final TdyProperties props;

    public MasterDataLoader(JdbcTemplate jdbc, TdyProperties props) {
        this.jdbc = jdbc;
        this.props = props;
    }

    @EventListener(ApplicationReadyEvent.class)
    @Order(1) // DemoDataInitializer(2) → IncidentCollectJob(3) → RouteSyncJob(10) 보다 먼저
    public void onStartup() {
        if (!props.getMaster().isAutoLoad()) {
            log.info("[마스터] tdy.master.auto-load=false — 적재 건너뜀");
            return;
        }
        try {
            loadAll();
        } catch (Exception e) {
            log.error("[마스터] 적재 실패 — 서버는 계속 뜨지만 노선/정류장 데이터가 비어 있을 수 있습니다", e);
        }
    }

    /** 파일을 순서대로 (정류장 → 노선 → 순서 → 화장실) 적재. 바뀐 파일만. */
    public void loadAll() throws Exception {
        boolean changed = false;
        changed |= loadIfChanged("stops", "db/data/stops.csv", this::insertStops);
        changed |= loadIfChanged("routes", "db/data/routes.csv", this::insertRoutes);
        changed |= loadIfChanged("route_stops", "db/data/route_stops.csv", this::insertRouteStops);
        changed |= loadIfChanged("toilets", "db/data/toilets.csv", this::insertToilets);
        if (changed) {
            log.info("[마스터] 적재 완료 — 정류장 {} / 노선 {} / 정류장순서 {}",
                    count("stops"), count("routes"), count("route_stops"));
        } else {
            log.info("[마스터] CSV 변경 없음 — 정류장 {} / 노선 {} / 정류장순서 {} (기존 데이터 사용)",
                    count("stops"), count("routes"), count("route_stops"));
        }
    }

    @FunctionalInterface
    interface Inserter { int insert(List<String[]> rows) throws Exception; }

    private boolean loadIfChanged(String dataset, String path, Inserter inserter) throws Exception {
        ClassPathResource res = new ClassPathResource(path);
        if (!res.exists()) {
            log.warn("[마스터] {} 없음 — 건너뜀", path);
            return false;
        }
        byte[] bytes = res.getInputStream().readAllBytes();
        String checksum = sha256(bytes);
        Integer already = jdbc.query(
                "SELECT row_count FROM master_data_loads WHERE dataset = ? AND checksum = ? ORDER BY id DESC LIMIT 1",
                rs -> rs.next() ? rs.getInt(1) : null, dataset, checksum);
        if (already != null && count(dataset) >= already) {
            return false; // 같은 파일을 이미 넣었고 테이블도 비어 있지 않음
        }
        List<String[]> rows = readCsv(bytes);
        log.info("[마스터] {} 적재 시작: {}행", dataset, rows.size());
        long t0 = System.currentTimeMillis();
        int n = inserter.insert(rows);
        jdbc.update("INSERT INTO master_data_loads (dataset, checksum, row_count) VALUES (?, ?, ?)", dataset, checksum, n);
        log.info("[마스터] {} 적재 완료: {}행, {}초", dataset, n, (System.currentTimeMillis() - t0) / 1000);
        return true;
    }

    // ---------- 테이블별 insert ----------

    @Transactional
    int insertStops(List<String[]> rows) {
        // stop_id,name,stop_number,region,lat,lng
        String sql = "INSERT INTO stops (stop_id, name, stop_number, region, lat, lng, synced_at) VALUES (?,?,?,?,?,?,?) "
                + "ON CONFLICT (stop_id) DO UPDATE SET name = EXCLUDED.name, stop_number = EXCLUDED.stop_number, "
                + "region = EXCLUDED.region, lat = EXCLUDED.lat, lng = EXCLUDED.lng, synced_at = EXCLUDED.synced_at";
        Timestamp now = Timestamp.from(Instant.now());
        return batch(sql, rows, (ps, r) -> {
            ps.setString(1, r[0]);
            ps.setString(2, r[1]);
            setNullable(ps, 3, r[2]);
            ps.setString(4, r[3]);
            ps.setDouble(5, Double.parseDouble(r[4]));
            ps.setDouble(6, Double.parseDouble(r[5]));
            ps.setTimestamp(7, now);
        });
    }

    @Transactional
    int insertRoutes(List<String[]> rows) {
        // route_id,number,region,type,origin,destination,is_express,headway_min,first_bus,last_bus
        String sql = "INSERT INTO routes (route_id, number, region, type, origin, destination, is_express, headway_min, first_bus, last_bus, synced_at) "
                + "VALUES (?,?,?,?,?,?,?,?,?,?,?) ON CONFLICT (route_id) DO UPDATE SET number = EXCLUDED.number, region = EXCLUDED.region, "
                + "type = EXCLUDED.type, origin = EXCLUDED.origin, destination = EXCLUDED.destination, is_express = EXCLUDED.is_express, "
                + "headway_min = EXCLUDED.headway_min, first_bus = EXCLUDED.first_bus, last_bus = EXCLUDED.last_bus, synced_at = EXCLUDED.synced_at";
        Timestamp now = Timestamp.from(Instant.now());
        return batch(sql, rows, (ps, r) -> {
            ps.setString(1, r[0]);
            ps.setString(2, r[1]);
            ps.setString(3, r[2]);
            setNullable(ps, 4, r[3]);
            setNullable(ps, 5, r[4]);
            setNullable(ps, 6, r[5]);
            ps.setBoolean(7, "true".equalsIgnoreCase(r[6]));
            if (r[7] == null || r[7].isBlank()) ps.setNull(8, Types.INTEGER); else ps.setInt(8, Integer.parseInt(r[7]));
            setNullable(ps, 9, r[8]);
            setNullable(ps, 10, r[9]);
            ps.setTimestamp(11, now);
        });
    }

    @Transactional
    int insertRouteStops(List<String[]> rows) {
        // route_id,seq,stop_id,direction,dist_m — 파일에 있는 노선은 기존 순서를 지우고 다시 넣는다
        List<String> routeIds = rows.stream().map(r -> r[0]).distinct().toList();
        for (int i = 0; i < routeIds.size(); i += BATCH) {
            List<String> part = routeIds.subList(i, Math.min(i + BATCH, routeIds.size()));
            jdbc.batchUpdate("DELETE FROM route_stops WHERE route_id = ?",
                    part.stream().map(id -> new Object[]{id}).toList());
        }
        String sql = "INSERT INTO route_stops (route_id, seq, stop_id, direction, dist_m) VALUES (?,?,?,?,?) "
                + "ON CONFLICT (route_id, seq) DO UPDATE SET stop_id = EXCLUDED.stop_id, direction = EXCLUDED.direction, dist_m = EXCLUDED.dist_m";
        return batch(sql, rows, (ps, r) -> {
            ps.setString(1, r[0]);
            ps.setInt(2, Integer.parseInt(r[1]));
            ps.setString(3, r[2]);
            setNullable(ps, 4, r[3]);
            if (r[4] == null || r[4].isBlank()) ps.setNull(5, Types.INTEGER); else ps.setInt(5, (int) Double.parseDouble(r[4]));
        });
    }

    @Transactional
    int insertToilets(List<String[]> rows) {
        // name,kind,region,address,open_hours,lat,lng — 다른 테이블이 참조하지 않으므로 전부 지우고 다시 넣는다
        jdbc.update("DELETE FROM toilets");
        String sql = "INSERT INTO toilets (name, kind, region, address, open_hours, lat, lng) VALUES (?,?,?,?,?,?,?)";
        return batch(sql, rows, (ps, r) -> {
            ps.setString(1, r[0]);
            setNullable(ps, 2, r[1]);
            setNullable(ps, 3, r[2]);
            setNullable(ps, 4, r[3]);
            setNullable(ps, 5, r[4]);
            ps.setDouble(6, Double.parseDouble(r[5]));
            ps.setDouble(7, Double.parseDouble(r[6]));
        });
    }

    // ---------- 유틸 ----------

    @FunctionalInterface
    interface RowSetter { void set(PreparedStatement ps, String[] row) throws java.sql.SQLException; }

    private int batch(String sql, List<String[]> rows, RowSetter setter) {
        int total = 0;
        for (int i = 0; i < rows.size(); i += BATCH) {
            List<String[]> part = rows.subList(i, Math.min(i + BATCH, rows.size()));
            jdbc.batchUpdate(sql, part, part.size(), (ps, r) -> setter.set(ps, r));
            total += part.size();
            if (total % 50000 == 0) log.info("[마스터]   … {}행", total);
        }
        return total;
    }

    private static void setNullable(PreparedStatement ps, int idx, String v) throws java.sql.SQLException {
        if (v == null || v.isBlank()) ps.setNull(idx, Types.VARCHAR); else ps.setString(idx, v);
    }

    private int count(String table) {
        Integer n = jdbc.queryForObject("SELECT COUNT(*) FROM " + table, Integer.class);
        return n == null ? 0 : n;
    }

    /** 아주 단순한 CSV 파서 — 따옴표 안의 쉼표만 처리 (우리 파일은 따옴표/줄바꿈이 값 안에 없음) */
    static List<String[]> readCsv(byte[] bytes) throws Exception {
        List<String[]> out = new ArrayList<>();
        try (BufferedReader br = new BufferedReader(new InputStreamReader(new java.io.ByteArrayInputStream(bytes), StandardCharsets.UTF_8))) {
            String line = br.readLine(); // 헤더
            if (line == null) return out;
            int cols = line.replace("﻿", "").split(",", -1).length;
            while ((line = br.readLine()) != null) {
                if (line.isBlank()) continue;
                String[] f = splitCsv(line, cols);
                out.add(f);
            }
        }
        return out;
    }

    private static String[] splitCsv(String line, int cols) {
        String[] out = new String[cols];
        StringBuilder cur = new StringBuilder();
        boolean inQ = false;
        int c = 0;
        for (int i = 0; i < line.length(); i++) {
            char ch = line.charAt(i);
            if (ch == '"') {
                if (inQ && i + 1 < line.length() && line.charAt(i + 1) == '"') { cur.append('"'); i++; }
                else inQ = !inQ;
            } else if (ch == ',' && !inQ) {
                if (c < cols) out[c++] = cur.toString();
                cur.setLength(0);
            } else cur.append(ch);
        }
        if (c < cols) out[c++] = cur.toString();
        while (c < cols) out[c++] = "";
        return out;
    }

    private static String sha256(byte[] bytes) throws Exception {
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
    }
}
