-- 스케줄러 일정 ↔ 카카오 톡캘린더 연동: 톡캘린더 일정 id
--   src = '직접'|'google' 인 일정: 우리가 톡캘린더에 등록한 일정의 event_id (수정·삭제에 쓴다)
--   src = 'kakao' 인 일정: 톡캘린더에서 가져온 일정의 표시 (카카오가 남의 일정은 id 를 주지 않아 't_<시작 시각>' 형태, 중복 가져오기 방지용)
ALTER TABLE schedules ADD COLUMN kcal_id VARCHAR(300);
