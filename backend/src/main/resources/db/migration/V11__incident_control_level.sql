-- 이례상황 분류: 행진 여부 × 통제 수준 (FR-11). 종류별로 범위와 "얼마나 느려지는지"를 다르게 주기 위한 칸.
--   march         : 행진·행사 코스처럼 움직이는 행렬이면 true
--   control_level : NONE(통제 없음) | PARTIAL(n차선 통제) | FULL(전면통제). 분류하지 않는 원천(TOPIS·도시데이터)은 NULL
-- 지금은 서울경찰청(SPATIC) 글만 채운다 (SpaticProtestSource). 기존 행은 다음 수집 때 채워진다.
ALTER TABLE incidents ADD COLUMN march BOOLEAN NOT NULL DEFAULT false;
ALTER TABLE incidents ADD COLUMN control_level VARCHAR(10);
