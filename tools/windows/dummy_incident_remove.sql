-- 점검용 더미 이례상황 지우기 (dummy_incident_add.sql 로 넣은 것만). 영향 노선(incident_routes)은 함께 지워진다(ON DELETE CASCADE)
DELETE FROM incidents WHERE source = 'MANUAL' AND source_ref LIKE 'dummy-%';
SELECT count(*) AS "남은 더미" FROM incidents WHERE source = 'MANUAL' AND source_ref LIKE 'dummy-%';
