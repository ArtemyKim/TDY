-- 안드로이드 앱(Capacitor) 푸시용 FCM 기기 토큰 (FcmSender).
-- 브라우저 웹 푸시 구독(push_subscriptions)과 별개다 — 앱 안의 WebView 는 웹 푸시를 못 받아 FCM 으로 보낸다.
--   token : 기기(앱 설치)마다 하나. 같은 기기에서 다른 계정으로 로그인하면 주인(user_id)이 바뀐다 (UNIQUE + upsert).
-- FCM 이 "등록되지 않은 토큰"(404)이라고 답하면 FcmSender 가 지운다.
CREATE TABLE IF NOT EXISTS fcm_tokens (
  id         BIGSERIAL PRIMARY KEY,
  user_id    BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
  token      TEXT UNIQUE NOT NULL,
  created_at TIMESTAMPTZ DEFAULT now()
);
CREATE INDEX IF NOT EXISTS idx_fcm_tokens_user ON fcm_tokens(user_id);
