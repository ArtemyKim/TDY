-- 스케줄러 일정 알림 발송 기록 (ScheduleAlarmScheduler).
--   pre_sent_at  : 미리 알림(출발 시각 pre_min 분 전)을 보낸 시각
--   lead_sent_at : 출발 알림(출발 시각 lead_min 분 전)을 보낸 시각
-- 둘 다 일정당 한 번. 일정의 날짜·출발 시각·알림 분을 바꾸면 ScheduleMapper.update 가 비워서 다시 울리게 한다.
ALTER TABLE schedules ADD COLUMN IF NOT EXISTS pre_sent_at TIMESTAMPTZ;
ALTER TABLE schedules ADD COLUMN IF NOT EXISTS lead_sent_at TIMESTAMPTZ;
