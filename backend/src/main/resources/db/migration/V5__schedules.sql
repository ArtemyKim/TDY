-- 스케줄러 일정 (계정별 서버 저장). 예전에는 브라우저 localStorage('tdy.schedules')에만 있었다.
-- 루틴과 달리 요일 반복이 아니라 "특정 날짜 한 번". 장소·경로는 화면에서 고른 모양 그대로 JSON 으로 둔다
CREATE TABLE schedules (
  id             BIGSERIAL PRIMARY KEY,
  user_id        BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
  title          VARCHAR(60) NOT NULL,
  color          VARCHAR(9),
  alarm_on       BOOLEAN NOT NULL DEFAULT true,     -- 알림 받기
  date           DATE NOT NULL,
  depart_time    VARCHAR(5) NOT NULL,               -- 출발 시각 HH:mm
  from_json      TEXT,                              -- {name,lat,lng,...} (구글 캘린더에서 가져오면 비어 있을 수 있음)
  to_json        TEXT,
  itinerary_json TEXT,                              -- 고른 경로 스냅샷 (Itinerary)
  route_source   VARCHAR(10),                       -- KAKAO | TMAP | MOCK
  pre_min        INT,                               -- 미리 알림(분 전). NULL = 없음
  lead_min       INT NOT NULL DEFAULT 5,            -- 출발 알림을 나갈 시각보다 몇 분 먼저
  src            VARCHAR(10) NOT NULL DEFAULT '직접', -- 직접 | google
  gcal_id        VARCHAR(300),                      -- 구글 캘린더 일정 id (중복 가져오기 방지)
  gcal_loc       VARCHAR(500),                      -- 구글 캘린더 장소 원문
  created_at     TIMESTAMPTZ DEFAULT now(),
  updated_at     TIMESTAMPTZ DEFAULT now()
);
CREATE INDEX schedules_user_date_idx ON schedules(user_id, date);
