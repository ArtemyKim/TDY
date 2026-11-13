-- 탈때야(TDY) v2 초기 스키마 (docs/DB.md 기준, PostgreSQL 16)
-- 스키마를 바꿀 때는 이 파일을 고치지 말고 새 V파일을 추가한다.
-- 노선·정류장·정류장순서는 MasterDataLoader 가 resources/db/data/*.csv 로 적재한다.

-- ======================================================================
-- 마스터 (CSV 적재, v1 과 동일)
-- ======================================================================
CREATE TABLE routes (
  route_id    VARCHAR(20) PRIMARY KEY,
  number      VARCHAR(20) NOT NULL,
  region      VARCHAR(10) NOT NULL,          -- GG | SEOUL
  type        VARCHAR(20),                   -- 광역직행 | 간선 | 지선 | 마을 ...
  origin      VARCHAR(100),
  destination VARCHAR(100),
  is_express  BOOLEAN DEFAULT false,
  headway_min INT,
  first_bus   VARCHAR(5),
  last_bus    VARCHAR(5),
  synced_at   TIMESTAMPTZ
);
CREATE INDEX routes_number_idx ON routes(number);

CREATE TABLE stops (
  stop_id     VARCHAR(20) PRIMARY KEY,
  name        VARCHAR(100) NOT NULL,
  stop_number VARCHAR(20),
  region      VARCHAR(10),
  lat         DOUBLE PRECISION NOT NULL,
  lng         DOUBLE PRECISION NOT NULL,
  synced_at   TIMESTAMPTZ
);
CREATE INDEX stops_name_idx ON stops(name);
CREATE INDEX stops_lat_lng_idx ON stops(lat, lng);

-- 노선-정류장 순서 (FR-03). dist_m = 기점부터 누적거리(경기도 제공, 서울은 NULL)
CREATE TABLE route_stops (
  route_id  VARCHAR(20) REFERENCES routes(route_id),
  seq       INT NOT NULL,
  stop_id   VARCHAR(20) REFERENCES stops(stop_id),
  direction VARCHAR(50),
  dist_m    INT,
  PRIMARY KEY (route_id, seq)
);
CREATE INDEX route_stops_stop_idx ON route_stops(stop_id);

-- 노선 도로 형상 (서울은 API 형상, 경기는 비움 → 정류장 직선)
CREATE TABLE route_paths (
  route_id VARCHAR(20) REFERENCES routes(route_id),
  seq      INT,
  lat      DOUBLE PRECISION,
  lng      DOUBLE PRECISION,
  PRIMARY KEY (route_id, seq)
);

-- 지하철 역사 (EI-10). line_color 는 호선 배지 색
CREATE TABLE stations (
  station_id VARCHAR(20) PRIMARY KEY,
  name       VARCHAR(100),
  line       VARCHAR(20),
  line_color VARCHAR(9),
  lat        DOUBLE PRECISION,
  lng        DOUBLE PRECISION,
  synced_at  TIMESTAMPTZ
);
CREATE INDEX stations_name_idx ON stations(name);

CREATE TABLE holidays (
  date DATE PRIMARY KEY,
  name VARCHAR(50)
);

-- CSV 적재 이력 (같은 파일을 다시 넣지 않기 위함)
CREATE TABLE master_data_loads (
  id        BIGSERIAL PRIMARY KEY,
  dataset   VARCHAR(30) NOT NULL,
  checksum  VARCHAR(64) NOT NULL,
  row_count INT NOT NULL,
  loaded_at TIMESTAMPTZ DEFAULT now()
);

-- ======================================================================
-- 사용자 (FR-08, NFR-03, NFR-07)
-- ======================================================================
CREATE TABLE users (
  id                 BIGSERIAL PRIMARY KEY,
  login_id           VARCHAR(16) UNIQUE NOT NULL,
  password_hash      VARCHAR(100) NOT NULL,
  email              VARCHAR(120) NOT NULL,
  nickname           VARCHAR(10) NOT NULL,
  role               VARCHAR(20) DEFAULT 'ROLE_USER',
  agree_location     BOOLEAN DEFAULT false,
  set_push           BOOLEAN DEFAULT true,
  set_depart_alarm   BOOLEAN DEFAULT true,
  set_boarding_check BOOLEAN DEFAULT true,
  set_alight_alarm   BOOLEAN DEFAULT true,
  created_at         TIMESTAMPTZ DEFAULT now()
);

CREATE TABLE password_reset_tokens (
  id         BIGSERIAL PRIMARY KEY,
  user_id    BIGINT REFERENCES users(id) ON DELETE CASCADE,
  token      VARCHAR(64) UNIQUE,
  expires_at TIMESTAMPTZ,
  used       BOOLEAN DEFAULT false
);

CREATE TABLE push_subscriptions (
  id         BIGSERIAL PRIMARY KEY,
  user_id    BIGINT REFERENCES users(id) ON DELETE CASCADE,
  endpoint   TEXT UNIQUE NOT NULL,
  p256dh     TEXT NOT NULL,
  auth       TEXT NOT NULL,
  created_at TIMESTAMPTZ DEFAULT now()
);

-- ======================================================================
-- 루틴 (FR-06, FR-07) — 장소 → 장소 + 선택한 경로(스냅샷) 여러 개
-- ======================================================================
CREATE TABLE routines (
  id                BIGSERIAL PRIMARY KEY,
  user_id           BIGINT REFERENCES users(id) ON DELETE CASCADE,
  name              VARCHAR(30) NOT NULL,
  from_name         VARCHAR(100) NOT NULL,          -- 출발 장소 (집 등)
  from_lat          DOUBLE PRECISION NOT NULL,
  from_lng          DOUBLE PRECISION NOT NULL,
  to_name           VARCHAR(100) NOT NULL,          -- 도착 장소 (회사 등)
  to_lat            DOUBLE PRECISION NOT NULL,
  to_lng            DOUBLE PRECISION NOT NULL,
  board_time        VARCHAR(5) NOT NULL,            -- 첫 대중교통 구간의 희망 탑승 시각 HH:mm
  walk_adjust_min   INT DEFAULT 0,                  -- 도보 보정(±분). 기본 도보 시간은 경로 스냅샷의 walk_to_first_min
  notify_min        INT DEFAULT 10,
  days              VARCHAR(30) NOT NULL,           -- 'MON,TUE,WED'
  widget_start_time VARCHAR(5),
  depart_alarm      BOOLEAN DEFAULT true,
  boarding_check    BOOLEAN DEFAULT true,
  failover_transit  BOOLEAN DEFAULT true,
  alight_alarm      BOOLEAN DEFAULT true,
  show_on_map       BOOLEAN DEFAULT true,           -- 지도 메인에 이 루틴 경로를 항상 표시
  enabled           BOOLEAN DEFAULT true,
  created_at        TIMESTAMPTZ DEFAULT now(),
  updated_at        TIMESTAMPTZ DEFAULT now()
);

-- 루틴에 선택한 경로 (카카오 경로 스냅샷). priority 0 = 첫 번째. 매일 외부 API 를 다시 부르지 않고 이 스냅샷을 쓴다
CREATE TABLE routine_itineraries (
  id                 BIGSERIAL PRIMARY KEY,
  routine_id         BIGINT REFERENCES routines(id) ON DELETE CASCADE,
  priority           INT NOT NULL DEFAULT 0,
  first_mode         VARCHAR(10) NOT NULL,          -- BUS | SUBWAY (첫 대중교통 구간)
  summary            VARCHAR(200),                  -- "1004 외 1 · 환승 0회"
  total_min          INT NOT NULL,
  transfers          INT NOT NULL DEFAULT 0,
  fare               INT,
  walk_to_first_min  INT NOT NULL DEFAULT 0,        -- 출발지 → 첫 승차 정류장 도보(분)
  walk_from_last_min INT NOT NULL DEFAULT 0,        -- 마지막 하차 정류장 → 도착지 도보(분)
  first_stop_id      VARCHAR(20),                   -- 첫 승차 정류장 (매칭된 경우) — 알람·실시간 보정 기준
  last_stop_id       VARCHAR(20),                   -- 마지막 하차 정류장 (매칭된 경우)
  last_lat           DOUBLE PRECISION,              -- 마지막 하차 지점 좌표 — 하차 알림(300m) 기준
  last_lng           DOUBLE PRECISION,
  itinerary_json     TEXT NOT NULL,                 -- Itinerary 전체(구간·형상·매칭 노선) JSON
  selected_json      TEXT NOT NULL DEFAULT '{}'     -- 구간별 사용자가 고른 노선 {"legIdx":["routeId",...]} (비면 매칭된 노선 전부)
);
CREATE INDEX idx_routine_itineraries_routine ON routine_itineraries(routine_id, priority);

-- 오늘 상태: 사용자 수동 대상 변경·출발 확인·탑승 결과·알림 발송 이력
CREATE TABLE routine_daily (
  id                     BIGSERIAL PRIMARY KEY,
  routine_id             BIGINT REFERENCES routines(id) ON DELETE CASCADE,
  date                   DATE NOT NULL,
  target_itinerary_id    BIGINT,                    -- 오늘의 대상 경로 (routine_itineraries.id)
  target_route_id        VARCHAR(20),               -- 대상 경로 첫 버스 구간의 대상 노선
  target_overridden      BOOLEAN DEFAULT false,
  depart_sent_at         TIMESTAMPTZ,
  departed_at            TIMESTAMPTZ,
  boarding_check_sent_at TIMESTAMPTZ,
  boarding_result        VARCHAR(10),              -- BOARDED | MISSED | SKIPPED
  target_vehicle_id      VARCHAR(30),
  target_arrival_at      TIMESTAMPTZ,
  current_seat           INT,
  predicted_seat         INT,
  UNIQUE (routine_id, date)
);

-- ======================================================================
-- 이례상황 (FR-11)
-- ======================================================================
CREATE TABLE incidents (
  id          BIGSERIAL PRIMARY KEY,
  kind        VARCHAR(20) NOT NULL,                -- PROTEST | ACCIDENT | CONSTRUCTION | EVENT | CONTROL
  title       VARCHAR(200) NOT NULL,
  place_text  VARCHAR(300),
  starts_at   TIMESTAMPTZ NOT NULL,
  ends_at     TIMESTAMPTZ NOT NULL,
  source      VARCHAR(20) NOT NULL,                -- SMPA | ITS | MANUAL | DUMMY
  source_ref  VARCHAR(200),                        -- 원문 URL / ITS 이벤트 ID
  confidence  VARCHAR(10) DEFAULT 'MEDIUM',        -- HIGH | MEDIUM | LOW
  geom_type   VARCHAR(10) NOT NULL,                -- POINT | LINE | POLYGON
  geom_json   TEXT NOT NULL,                       -- [{"lat":..,"lng":..}, ...]
  radius_m    INT,                                 -- POINT/LINE 의 영향 반경
  detour_text VARCHAR(300),
  created_at  TIMESTAMPTZ DEFAULT now(),
  UNIQUE (source, source_ref)
);
CREATE INDEX incidents_time_idx ON incidents(starts_at, ends_at);

-- IncidentImpactService 가 geometry 와 route_stops/route_paths 를 겹쳐 계산 (수집 시 + 매시)
CREATE TABLE incident_routes (
  incident_id BIGINT REFERENCES incidents(id) ON DELETE CASCADE,
  route_id    VARCHAR(20) REFERENCES routes(route_id),
  from_seq    INT,
  to_seq      INT,
  PRIMARY KEY (incident_id, route_id)
);
CREATE INDEX incident_routes_route_idx ON incident_routes(route_id);

-- ======================================================================
-- 기타
-- ======================================================================
-- 즐겨찾기 (FR-09). PLACE 는 target_id = NULL, name+address+lat+lng 로 저장
CREATE TABLE favorites (
  id          BIGSERIAL PRIMARY KEY,
  user_id     BIGINT REFERENCES users(id) ON DELETE CASCADE,
  target_type VARCHAR(10) NOT NULL,                -- STOP | ROUTE | PLACE
  target_id   VARCHAR(20),
  name        VARCHAR(100),
  address     VARCHAR(200),
  lat         DOUBLE PRECISION,
  lng         DOUBLE PRECISION,
  sort_order  INT NOT NULL DEFAULT 0,
  created_at  TIMESTAMPTZ DEFAULT now(),
  UNIQUE (user_id, target_type, target_id)
);

-- 최근 검색 (FR-10) — 서비스에서 10건 초과분 삭제
CREATE TABLE recent_searches (
  id          BIGSERIAL PRIMARY KEY,
  user_id     BIGINT REFERENCES users(id) ON DELETE CASCADE,
  target_type VARCHAR(10),                         -- ROUTE | STOP | STATION | PLACE
  target_id   VARCHAR(20),
  name        VARCHAR(100),
  sub         VARCHAR(200),
  lat         DOUBLE PRECISION,
  lng         DOUBLE PRECISION,
  searched_at TIMESTAMPTZ DEFAULT now()
);

-- 익명 메신저 (정류장별). 24시간 지난 글은 배치가 삭제
CREATE TABLE chat_messages (
  id           BIGSERIAL PRIMARY KEY,
  stop_id      VARCHAR(20) REFERENCES stops(stop_id),
  user_id      BIGINT REFERENCES users(id) ON DELETE SET NULL,
  nickname     VARCHAR(20),
  avatar_color VARCHAR(9),
  content      VARCHAR(300) NOT NULL,
  created_at   TIMESTAMPTZ DEFAULT now()
);
CREATE INDEX chat_messages_stop_time_idx ON chat_messages(stop_id, created_at);

-- (사용자, 정류장, 날짜)마다 랜덤 닉네임·아바타색 유지
CREATE TABLE chat_nicknames (
  user_id      BIGINT REFERENCES users(id) ON DELETE CASCADE,
  stop_id      VARCHAR(20) REFERENCES stops(stop_id),
  date         DATE NOT NULL,
  nickname     VARCHAR(20) NOT NULL,
  avatar_color VARCHAR(9) NOT NULL,
  PRIMARY KEY (user_id, stop_id, date)
);

-- 버스 실시간 스냅샷 (예측 학습용 이력)
CREATE TABLE bus_snapshots (
  id           BIGSERIAL PRIMARY KEY,
  route_id     VARCHAR(20),
  vehicle_id   VARCHAR(30),
  stop_seq     INT,
  stop_id      VARCHAR(20),
  remain_seat  INT,
  congestion   VARCHAR(10),
  lat          DOUBLE PRECISION,
  lng          DOUBLE PRECISION,
  collected_at TIMESTAMPTZ NOT NULL
);
CREATE INDEX bus_snapshots_route_time_idx ON bus_snapshots(route_id, collected_at);
