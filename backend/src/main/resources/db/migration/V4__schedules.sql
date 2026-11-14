-- 스케줄러 일정 — 브라우저(localStorage) 저장에서 계정별 서버 저장으로 옮긴다 (API.md §11-1)
-- 루틴과 달리 요일 반복이 아니라 "특정 날짜 한 번". 선택한 경로는 스냅샷 JSON 한 칸에 보관한다.
CREATE TABLE schedules (
  id             BIGSERIAL PRIMARY KEY,
  user_id        BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
  title          VARCHAR(60) NOT NULL,
  color          VARCHAR(9),                    -- 화면 표시 색 (SCHEDULE_COLORS)
  enabled        BOOLEAN DEFAULT true,          -- 출발 알림 받기 (화면의 on)
  depart_date    DATE NOT NULL,                 -- 출발 날짜
  depart_time    VARCHAR(5) NOT NULL,           -- 출발 시각 HH:mm
  from_name      VARCHAR(100),                  -- 구글 캘린더에서 가져온 일정은 비어 있을 수 있다
  from_lat       DOUBLE PRECISION,
  from_lng       DOUBLE PRECISION,
  to_name        VARCHAR(100),
  to_lat         DOUBLE PRECISION,
  to_lng         DOUBLE PRECISION,
  itinerary_json TEXT,                          -- 선택한 경로(Itinerary) 스냅샷 JSON. 아직 안 고른 일정은 NULL
  source         VARCHAR(10),                   -- KAKAO | TMAP | MOCK | '' (경로 출처)
  pre_min        INT,                           -- 미리 알림(분). NULL = 없음, 0 = 출발 시각에
  lead_min       INT DEFAULT 5,                 -- 출발 알림을 출발 시각보다 몇 분 먼저
  src            VARCHAR(10) DEFAULT '직접',     -- 직접 | google (가져온 경로)
  gcal_id        VARCHAR(200),                  -- 구글 캘린더 일정 id — 같은 일정 두 번 가져오지 않기
  created_at     TIMESTAMPTZ DEFAULT now(),
  updated_at     TIMESTAMPTZ DEFAULT now()
);
CREATE INDEX schedules_user_date_idx ON schedules(user_id, depart_date);
-- 같은 사용자가 같은 구글 일정을 두 번 가져오는 것만 막는다 (gcal_id 가 없는 직접 등록은 제한 없음)
CREATE UNIQUE INDEX schedules_user_gcal_idx ON schedules(user_id, gcal_id) WHERE gcal_id IS NOT NULL;
