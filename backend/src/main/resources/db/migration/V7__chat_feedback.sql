-- V7: 정류장 메신저 참여·신뢰도 (👍 도움됐어요, 글 종류별 유효시간, 신뢰도 0~100)
-- 규칙 문서 "정류장 메신저 참여·신뢰도 규칙"(2026-11-17) / docs/API.md §12 · docs/DB.md

-- 글 종류 — 유효시간과 "정보성 제보" 여부를 정한다.
--   PASS 버스 통과 3분 · SEAT 탑승 후 잔여좌석 5분 · CROWD 혼잡도 10분 · FREE 자유글 24시간
-- 서버가 글 내용을 원탭 문구 목록과 맞춰 스스로 정한다 (클라이언트가 보내지 않는다 → 위조 불가)
ALTER TABLE chat_messages ADD COLUMN kind VARCHAR(8) NOT NULL DEFAULT 'FREE';
-- 👍 수. chat_likes 를 세어 넣는 집계 캐시 (글 목록 조회에서 조인하지 않기 위해)
ALTER TABLE chat_messages ADD COLUMN like_count INT NOT NULL DEFAULT 0;
-- "n명에게 도움이 됐어요" 알림을 이미 보낸 마지막 10의 배수 (10, 20, 30… 중복 발송 방지)
ALTER TABLE chat_messages ADD COLUMN notified_likes INT NOT NULL DEFAULT 0;

-- 👍 도움됐어요 — 한 계정이 한 글에 한 번만 (PK 로 보장). 취소는 없다
CREATE TABLE chat_likes (
  -- 글 id. **FK 를 걸지 않는다**: 글은 24시간 뒤 삭제되지만 광고 제거권은 최근 7·30일의 👍 을
  -- 세야 하므로, 글이 지워져도 👍 기록은 남아 있어야 한다 (오래된 👍 은 아래 TTL 로 따로 정리)
  message_id BIGINT NOT NULL,
  user_id    BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
  -- 글쓴이와 글 종류를 함께 둔다 — 글이 삭제된 뒤에도 "정보성 제보에 받은 👍" 을 셀 수 있게
  -- (chat_messages.user_id 는 탈퇴 시 NULL 이 되므로 FK 를 걸지 않는다)
  author_id  BIGINT NOT NULL,
  kind       VARCHAR(8) NOT NULL,
  created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
  PRIMARY KEY (message_id, user_id)
);
CREATE INDEX chat_likes_author_time_idx ON chat_likes(author_id, created_at);

-- 신뢰도 (0~100, 시작 50) — 보상이 아니라 품질 관리 장치.
-- 사용자에게 숫자는 보여 주지 않고, 쓸 수 있는 기능과 글 표시 방식만 정한다 (글 순서는 항상 최신순)
CREATE TABLE chat_trust (
  user_id           BIGINT PRIMARY KEY REFERENCES users(id) ON DELETE CASCADE,
  score             INT NOT NULL DEFAULT 50,
  write_block_until TIMESTAMPTZ,                   -- 도배 제재 30분 (서버를 다시 켜도 유지)
  last_penalty_at   TIMESTAMPTZ,                   -- 패널티 없이 7일을 보내면 +3 (주간 배치)
  recovered_on      DATE,                          -- 회복 +1 의 하루 상한(+5) 계산용
  recovered_today   INT NOT NULL DEFAULT 0,
  -- 주간 요약("이번 주 제보 n건")용 카운터. 글은 24시간 뒤 삭제되므로 세어서 보관한다
  week_start        DATE,
  week_posts        INT NOT NULL DEFAULT 0,
  updated_at        TIMESTAMPTZ NOT NULL DEFAULT now()
);
