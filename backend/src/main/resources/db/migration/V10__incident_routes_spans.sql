-- 이례상황 영향 구간을 노선당 여러 개 저장할 수 있게 한다 (FR-11).
-- 예전엔 (이례상황, 노선) 당 한 행이라 걸린 정류장 순번의 최소~최대를 한 구간으로 뭉쳤고,
-- 기점·종점이 같은 순환형 노선이나 같은 길을 왕복하는 노선은 노선 전체가 영향 구간이 됐다.
-- 이제 노선이 범위를 지나는 곳마다 한 행 (IncidentImpactService.affectedSpans). 기존 행은 서버가 켜질 때 다시 계산된다.
DELETE FROM incident_routes WHERE from_seq IS NULL; -- 기본키에 넣으려면 NULL 이 없어야 한다 (계산 결과는 항상 값이 있다)
ALTER TABLE incident_routes DROP CONSTRAINT incident_routes_pkey;
ALTER TABLE incident_routes ADD PRIMARY KEY (incident_id, route_id, from_seq);
