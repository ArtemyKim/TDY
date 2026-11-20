# 탈때야(TDY) v3 DB 스키마 (PostgreSQL 16, Flyway)

DB 이름 `tdy3` (v1 `tdy`, v2 `tdy2` 와 분리 — v2 와 루틴 구조가 달라 마이그레이션하지 않고 새로 만든다). 마이그레이션 `backend/src/main/resources/db/migration/`.
- `V1__init.sql` 스키마 전체, `V2__seed.sql` 공휴일·지하철역·데모 계정·더미 이례상황
- 노선·정류장·정류장 순서는 `MasterDataLoader` 가 `resources/db/data/*.csv` 로 적재 (v1 과 동일 방식, `master_data_loads` 로 중복 방지)

## 마스터 (CSV 적재, v1 과 동일)
```sql
routes      (route_id PK, number, region GG|SEOUL, type, origin, destination, is_express, headway_min, first_bus, last_bus, synced_at)
stops       (stop_id PK, name, stop_number, region, lat, lng, synced_at)
route_stops (route_id FK, seq, stop_id FK, direction, dist_m, PK(route_id, seq))
route_paths (route_id FK, seq, lat, lng, PK(route_id, seq))          -- 서울은 API 형상, 경기는 비움(정류장 직선)
stations    (station_id PK, name, line, line_color, lat, lng, synced_at)
holidays    (date PK, name)
master_data_loads (id, dataset, checksum, row_count, loaded_at)
toilets     (id BIGSERIAL PK, name, kind, region SEOUL|GG, address, open_hours, lat, lng)   -- V4. 정류장 300m 안 공중·개방화장실
```
`toilets` 는 `db/data/toilets.csv`(`tools/data-collector/build_toilets.py` 결과)가 바뀌면 `MasterDataLoader` 가 통째로 지우고 다시 넣는다 (다른 테이블이 참조하지 않음).

## 사용자
```sql
users (
  id BIGSERIAL PK, login_id VARCHAR(16) UNIQUE NOT NULL, password_hash VARCHAR(100) NOT NULL,
  email VARCHAR(120) NOT NULL, nickname VARCHAR(10) NOT NULL, role VARCHAR(20) DEFAULT 'ROLE_USER',
  agree_location BOOLEAN DEFAULT false,
  set_push BOOLEAN DEFAULT true, set_depart_alarm BOOLEAN DEFAULT true, set_boarding_check BOOLEAN DEFAULT true, set_alight_alarm BOOLEAN DEFAULT true,
  created_at TIMESTAMPTZ DEFAULT now()
)
password_reset_tokens (id, user_id FK CASCADE, token VARCHAR(64) UNIQUE, expires_at, used)
push_subscriptions    (id, user_id FK CASCADE, endpoint TEXT UNIQUE, p256dh, auth, created_at)
fcm_tokens            (id, user_id FK CASCADE NOT NULL, token TEXT UNIQUE NOT NULL, created_at)   -- V10. 안드로이드 앱 푸시(FCM) 기기 토큰
```
- 푸시를 받는 곳은 둘이다: 브라우저 = `push_subscriptions`(웹 푸시), 안드로이드 앱 = `fcm_tokens`(FCM). 발송은 양쪽 모두에 한다.
- `fcm_tokens.token` 은 기기(앱 설치)마다 하나. 같은 기기에서 다른 계정으로 로그인해 알림을 켜면 주인(`user_id`)이 바뀐다(upsert). FCM 이 등록이 풀린 토큰(404)이라고 답하면 서버가 지운다. 인덱스 `idx_fcm_tokens_user(user_id)`.

## 루틴 (장소 → 장소 + 경로 스냅샷)
```sql
routines (
  id BIGSERIAL PK, user_id FK CASCADE, name VARCHAR(30) NOT NULL,
  from_name VARCHAR(100), from_lat, from_lng, to_name VARCHAR(100), to_lat, to_lng,   -- 장소 (정류장이 아님)
  board_time VARCHAR(5) NOT NULL, walk_adjust_min INT DEFAULT 0, notify_min INT DEFAULT 10, days VARCHAR(30) NOT NULL,
  widget_start_time VARCHAR(5), depart_alarm, boarding_check, failover_transit, alight_alarm, show_on_map, enabled BOOLEAN DEFAULT true,
  created_at, updated_at
)
routine_itineraries (                 -- 선택한 경로 (카카오 응답 스냅샷). 매일 외부 API 를 다시 부르지 않는다
  id BIGSERIAL PK, routine_id FK CASCADE, priority INT, first_mode BUS|SUBWAY, summary VARCHAR(200),
  total_min, transfers, fare, walk_to_first_min, walk_from_last_min,
  first_stop_id, last_stop_id, last_lat, last_lng,        -- 매칭된 승·하차 정류장 / 하차 알림 좌표
  itinerary_json TEXT,                                     -- Itinerary 전체 (구간·형상·매칭 노선)
  selected_json TEXT                                       -- {"legIdx":["routeId",...]} 구간별 고른 노선
)
routine_daily (                       -- 오늘 상태: 사용자 수동 대상 변경·출발 확인·탑승 결과
  id BIGSERIAL PK, routine_id FK CASCADE, date DATE NOT NULL,
  target_itinerary_id BIGINT, target_route_id VARCHAR(20), target_overridden BOOLEAN DEFAULT false,
  depart_sent_at TIMESTAMPTZ, departed_at TIMESTAMPTZ, boarding_check_sent_at TIMESTAMPTZ,
  boarding_result VARCHAR(10),        -- BOARDED | MISSED | SKIPPED
  target_vehicle_id VARCHAR(30), target_arrival_at TIMESTAMPTZ, current_seat INT, predicted_seat INT,
  UNIQUE(routine_id, date)
)
```
`route_paths` 는 서울 노선 형상(API) 용으로 남아 있지만 루틴 지도는 스냅샷의 카카오 형상을 쓴다.

## 스케줄러 일정 (V5) — 계정별, 특정 날짜 한 번
```sql
schedules (
  id BIGSERIAL PK, user_id FK CASCADE NOT NULL, title VARCHAR(60) NOT NULL, color VARCHAR(9), alarm_on BOOLEAN DEFAULT true,
  date DATE NOT NULL, depart_time VARCHAR(5) NOT NULL,          -- 출발 시각 HH:mm
  from_json TEXT, to_json TEXT, itinerary_json TEXT,            -- 화면이 고른 장소·경로 스냅샷 JSON 그대로
  route_source VARCHAR(10), pre_min INT, lead_min INT DEFAULT 5,
  src VARCHAR(10) DEFAULT '직접',                               -- 직접 | google | kakao (어디서 온 일정인지)
  gcal_id VARCHAR(300), gcal_loc VARCHAR(500),                  -- 구글 캘린더 일정 id · 가져온 캘린더의 장소 원문
  kcal_id VARCHAR(300),                                         -- V6. 카카오 톡캘린더 일정 id
  pre_sent_at TIMESTAMPTZ, lead_sent_at TIMESTAMPTZ,            -- V9. 미리 알림·출발 알림을 보낸 시각 (일정당 한 번, 날짜·시각·알림 분을 바꾸면 비워짐)
  created_at, updated_at, INDEX(user_id, date)
)
```
`gcal_id`/`kcal_id`: 그 캘린더에서 가져온 일정이면 원본 id(중복 가져오기 방지), 아니면 우리가 등록한 일정의 id(수정·삭제용).
톡캘린더는 남의 서비스가 만든 일정의 id 를 주지 않아, 가져온 일정의 `kcal_id` 는 `t_<시작 시각>` 모양이다.
예전에는 브라우저 localStorage(`tdy.schedules`)에만 있었다. 프론트가 처음 불러올 때 남은 것을 로그인한 계정으로 옮긴다.

## 이례상황
```sql
incidents (
  id BIGSERIAL PK, kind VARCHAR(20) NOT NULL,          -- PROTEST | ACCIDENT | CONSTRUCTION | EVENT | CONTROL
  title VARCHAR(200) NOT NULL, place_text VARCHAR(300),
  starts_at TIMESTAMPTZ NOT NULL, ends_at TIMESTAMPTZ NOT NULL,
  source VARCHAR(20) NOT NULL,                         -- SPATIC | TOPIS | ITS | MANUAL
  source_ref VARCHAR(200),                             -- 원문 URL / ITS 이벤트 ID
  confidence VARCHAR(10) DEFAULT 'MEDIUM',
  geom_type VARCHAR(10) NOT NULL,                      -- POINT | LINE | POLYGON
  geom_json TEXT NOT NULL,                             -- [{"lat":..,"lng":..}, ...]
  radius_m INT,                                        -- POINT/LINE 의 영향 반경
  detour_text VARCHAR(300),
  created_at TIMESTAMPTZ DEFAULT now(), UNIQUE(source, source_ref)
)
incident_routes (incident_id FK CASCADE, route_id FK routes, from_seq INT, to_seq INT, PK(incident_id, route_id))
  -- IncidentImpactService 가 geometry 와 route_stops/route_paths 를 겹쳐 계산 (수집 시 + 매시)
```

## 기타
```sql
favorites (id, user_id FK CASCADE, target_type STOP|ROUTE|PLACE, target_id VARCHAR(20), name, address, lat, lng, sort_order, created_at,
           UNIQUE(user_id, target_type, target_id))   -- PLACE 는 target_id = NULL, name+lat+lng
recent_searches (id, user_id FK CASCADE, target_type, target_id, name, sub, lat, lng, searched_at)   -- 10건 유지
chat_messages (id, stop_id FK stops, user_id FK SET NULL, nickname VARCHAR(20), avatar_color VARCHAR(9), content VARCHAR(300), created_at,
               kind VARCHAR(8) DEFAULT 'FREE', like_count INT, notified_likes INT,   -- V7: 글 종류(유효시간)·👍 집계·도움 알림 기록
               typed BOOLEAN DEFAULT FALSE)   -- V8: 직접 쓴 글(원탭 문구와 글자가 다름) — 자유글 제한을 거는 기준
chat_nicknames (user_id, stop_id, date, nickname, avatar_color, PK(user_id, stop_id, date))   -- 하루·정류장 단위 랜덤 닉네임 유지
bus_snapshots (id, route_id, vehicle_id, stop_seq, stop_id, remain_seat, congestion, lat, lng, collected_at)  -- 예측 학습용
```

## V2 시드
- 공휴일 2026, 지하철역(김포골드라인·5호선·2호선·9호선 주요 역, line_color 포함)
- 데모 계정 `demo / demo1234!` (닉네임 데모, 이메일 demo@tdy.app)
- 데모 루틴(DemoDataInitializer): 출근 — 집(고촌) → 회사(충정로), `resources/demo/kakao_gochon_to_chungjeongno.json`(실제 카카오 응답)에서 1004·G6005 경로 2개를 선택, 09:00 / 퇴근 — 회사 → 집 18:30, 경로 API(카카오 또는 MOCK) 첫 경로
- 이례상황 시드 없음 (더미 2건은 제거됨 — SPATIC·TOPIS 실데이터 수집)
- 데모 메신저 글 몇 건 (데모 계정 소유, 정류장 232000356·112000430)


## topis_accidents (V3) — 서울시 실시간 돌발정보 원본
열린데이터광장 OA-13315 `AccInfo` 를 `TopisAccCollectJob` 이 기동 직후 + 5분마다 upsert. 앱 표시·영향 노선은 `incidents`(source `TOPIS`, source_ref `acc-<acc_id>`)를 쓰고, 이 테이블은 원본 보관·분석용.

| 열 | 내용 |
| --- | --- |
| acc_id (PK) | 돌발 아이디 |
| acc_type / acc_type_nm | 대분류 (A01 교통사고, A02 차량고장, A03 보행사고, A04 공사, A05 낙하물 …) — 이름은 AccMainCode 코드표에서 |
| acc_dtype / acc_dtype_nm | 세부 (01B01 추돌사고 …) — AccSubCode 코드표에서 |
| occr_at / exp_clr_at | 발생 / 해제 예정 일시 |
| link_id, acc_road_code | 서울시 표준링크 ID, 도로 코드 |
| tm_x, tm_y | 원본 좌표 (EPSG:5181, m) — `ST_SetSRID(ST_MakePoint(tm_x, tm_y), 5181)` 로 버퍼 분석 |
| lat, lng | WGS84 변환값 (`TmProjection`) |
| acc_info | 원문 |
| first_seen_at / last_seen_at / cleared_at | 처음·마지막 수집 시각, 목록에서 사라진 시각(해제 추정, 다시 나오면 NULL) |

## 메신저 참여·신뢰도 (V7) — 👍 도움됐어요, 신뢰도 0~100
규칙 문서 "정류장 메신저 참여·신뢰도 규칙"(2026-11-17) / `docs/API.md §12-1`.

```
chat_likes (message_id, user_id FK users CASCADE, author_id, kind, created_at, PK(message_id, user_id))
chat_trust (user_id PK FK users CASCADE, score DEFAULT 50, write_block_until, last_penalty_at,
            recovered_on, recovered_today, week_start, week_posts, updated_at)
```

- `chat_likes.message_id` 에는 **FK 를 걸지 않는다.** 글은 24시간 뒤 삭제되지만 광고 제거권은 최근 7·30일의 👍 을 세야 해서, 글이 지워져도 👍 기록은 남아야 한다. `author_id` 를 함께 두는 것도 같은 이유(글이 없어도 누가 받은 👍 인지 알 수 있게). `kind` 는 지금 집계에 쓰지 않지만(종류를 가리지 않고 센다) 나중에 종류별로 보려고 남겨 둔다. 31일이 지난 👍 은 `ChatCleanupJob` 이 지운다
- `chat_trust.week_posts` 는 주간 요약("제보 n건")용 카운터 — 글이 24시간 뒤 사라지므로 셀 때마다 올려 둔다. 매주 월요일 `ChatWeeklyJob` 이 요약을 보내고 0으로 초기화한다
- `score` 는 **사용자에게 보여 주지 않는다.** 구간(80+/50+/30+/그 외)이 자유글 한도와 말풍선 표시(✓·접기)만 정하고, 글 순서는 항상 최신순이다

