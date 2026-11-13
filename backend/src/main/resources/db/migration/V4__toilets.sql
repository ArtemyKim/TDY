-- 버스 정류장 300m 안의 공중·개방화장실 (서울 공중화장실 위치정보 + 전국공중화장실표준데이터 경기도분)
-- MasterDataLoader 가 db/data/toilets.csv(tools/data-collector/build_toilets.py 결과)로 통째로 다시 채운다
CREATE TABLE toilets (
  id          BIGSERIAL PRIMARY KEY,
  name        VARCHAR(200) NOT NULL,
  kind        VARCHAR(20),                 -- 서울: 공공개방|민간개방, 경기: 공중화장실|개방화장실|간이화장실 (원본 표기)
  region      VARCHAR(10),                 -- SEOUL | GG (원본 파일 기준)
  address     VARCHAR(300),
  open_hours  VARCHAR(500),                -- 원본 개방시간 문구 (서울은 "(휴무: …)" 덧붙임)
  lat         DOUBLE PRECISION NOT NULL,
  lng         DOUBLE PRECISION NOT NULL
);
CREATE INDEX toilets_lat_lng_idx ON toilets(lat, lng);
