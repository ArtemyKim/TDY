-- 서울시 실시간 돌발정보 원본 (열린데이터광장 OA-13315 "AccInfo", TOPIS) — TopisAccCollectJob 이 5분마다 갱신
-- 앱 화면·영향 노선 계산은 incidents(source='TOPIS', source_ref='acc-<acc_id>') 를 쓰고,
-- 이 테이블은 원본 보관·분석(지연계수 연구 등)용. 해제된 돌발도 지우지 않고 cleared_at 만 채운다.
CREATE TABLE topis_accidents (
  acc_id         VARCHAR(20) PRIMARY KEY,     -- 돌발 아이디
  acc_type       VARCHAR(10),                 -- 대분류 코드 (A01 교통사고, A04 공사, A10 …)
  acc_type_nm    VARCHAR(50),
  acc_dtype      VARCHAR(10),                 -- 세부 코드 (01B01 추돌사고 …)
  acc_dtype_nm   VARCHAR(50),
  occr_at        TIMESTAMPTZ,                 -- 발생 일시 (occr_date + occr_time)
  exp_clr_at     TIMESTAMPTZ,                 -- 해제 예정 일시
  link_id        VARCHAR(20),                 -- 서울시 표준링크 ID
  acc_road_code  VARCHAR(10),
  tm_x           DOUBLE PRECISION,            -- 원본 좌표 grs80tm_x (EPSG:5181, m) — 버퍼 분석용
  tm_y           DOUBLE PRECISION,
  lat            DOUBLE PRECISION,            -- 변환한 WGS84 (지도 표시용)
  lng            DOUBLE PRECISION,
  acc_info       TEXT,                        -- 돌발 내용 원문
  first_seen_at  TIMESTAMPTZ DEFAULT now(),   -- 처음 수집한 시각
  last_seen_at   TIMESTAMPTZ DEFAULT now(),   -- 마지막으로 목록에 있던 시각
  cleared_at     TIMESTAMPTZ                  -- 목록에서 사라진 시각 (= 실제 해제 추정). 다시 나타나면 NULL
);
CREATE INDEX topis_accidents_occr_idx ON topis_accidents(occr_at);
CREATE INDEX topis_accidents_type_idx ON topis_accidents(acc_type);
CREATE INDEX topis_accidents_open_idx ON topis_accidents(cleared_at) WHERE cleared_at IS NULL;
