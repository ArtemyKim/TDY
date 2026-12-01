-- 점검용 더미 이례상황 넣기 (개발 DB 전용, 여러 번 실행해도 한 건만 유지 — 실행할 때마다 기간이 "오늘 0시 ~ 모레 0시"로 다시 잡힌다)
--   행진 있음 · 1개차로 통제(n차선) — 구로10 노선의 구로구청 → 구로고등학교 → 대림역4번출구 구간 (정류장 순번 26~28)
--   source = MANUAL, source_ref = dummy-… 로 넣어 실제 수집(SPATIC·TOPIS·도시데이터)과 섞이지 않고, dummy_incident_remove.sql 로 한 번에 지운다
-- 넣은 뒤: 영향 노선(incident_routes)은 서버가 계산한다 → 서버를 다시 켜거나 매시 5분 재계산을 기다린다
-- 좌표는 stops 테이블의 세 정류장 좌표 그대로, 반경 150m 는 spatic-line-radius-m.partial 과 같은 값
INSERT INTO incidents (kind, title, place_text, starts_at, ends_at, source, source_ref, confidence,
                       geom_type, geom_json, radius_m, detour_text, march, control_level)
VALUES ('PROTEST',
        '[더미] 행진 구로구청 → 구로고등학교 → 대림역4번출구',
        '[점검용 더미] 행진 구로구청 → 구로고등학교 → 대림역4번출구 (1개차로)',
        date_trunc('day', now() AT TIME ZONE 'Asia/Seoul') AT TIME ZONE 'Asia/Seoul',
        date_trunc('day', now() AT TIME ZONE 'Asia/Seoul') AT TIME ZONE 'Asia/Seoul' + interval '2 days',
        'MANUAL', 'dummy-march-guro10', 'MEDIUM',
        'LINE',
        '[{"lat":37.49456195,"lng":126.8879268},{"lat":37.49656811,"lng":126.8915775},{"lat":37.49440806,"lng":126.8941899}]',
        150,
        '1개차로 통제 신고 (행진) · 점검용 더미',
        true, 'PARTIAL')
ON CONFLICT (source, source_ref) DO UPDATE SET
  starts_at = EXCLUDED.starts_at, ends_at = EXCLUDED.ends_at,
  title = EXCLUDED.title, place_text = EXCLUDED.place_text, geom_type = EXCLUDED.geom_type, geom_json = EXCLUDED.geom_json,
  radius_m = EXCLUDED.radius_m, detour_text = EXCLUDED.detour_text, march = EXCLUDED.march, control_level = EXCLUDED.control_level;

SELECT id, title, starts_at, ends_at, march, control_level FROM incidents WHERE source = 'MANUAL' AND source_ref LIKE 'dummy-%';
