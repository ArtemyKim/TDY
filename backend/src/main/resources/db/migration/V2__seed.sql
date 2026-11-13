-- 탈때야(TDY) v2 시드: 2026년 공휴일 + 주요 지하철역 (docs/DB.md §V2 시드)
-- 데모 계정·데모 루틴·더미 이례상황·데모 메신저 글은 DemoDataInitializer 가 기동 시 만든다
-- (BCrypt 해시를 SQL 에 고정하지 않기 위함). 노선·정류장은 MasterDataLoader 가 CSV 로 적재한다.

-- ---------------- 공휴일 2026 ----------------
INSERT INTO holidays (date, name) VALUES ('2026-01-01','신정');
INSERT INTO holidays (date, name) VALUES ('2026-02-16','설날 연휴');
INSERT INTO holidays (date, name) VALUES ('2026-02-17','설날');
INSERT INTO holidays (date, name) VALUES ('2026-02-18','설날 연휴');
INSERT INTO holidays (date, name) VALUES ('2026-03-01','삼일절');
INSERT INTO holidays (date, name) VALUES ('2026-03-02','대체공휴일(삼일절)');
INSERT INTO holidays (date, name) VALUES ('2026-05-05','어린이날');
INSERT INTO holidays (date, name) VALUES ('2026-05-24','부처님오신날');
INSERT INTO holidays (date, name) VALUES ('2026-05-25','대체공휴일(부처님오신날)');
INSERT INTO holidays (date, name) VALUES ('2026-06-03','지방선거');
INSERT INTO holidays (date, name) VALUES ('2026-06-06','현충일');
INSERT INTO holidays (date, name) VALUES ('2026-08-15','광복절');
INSERT INTO holidays (date, name) VALUES ('2026-08-17','대체공휴일(광복절)');
INSERT INTO holidays (date, name) VALUES ('2026-09-24','추석 연휴');
INSERT INTO holidays (date, name) VALUES ('2026-09-25','추석');
INSERT INTO holidays (date, name) VALUES ('2026-09-26','추석 연휴');
INSERT INTO holidays (date, name) VALUES ('2026-09-28','대체공휴일(추석)');
INSERT INTO holidays (date, name) VALUES ('2026-10-03','개천절');
INSERT INTO holidays (date, name) VALUES ('2026-10-05','대체공휴일(개천절)');
INSERT INTO holidays (date, name) VALUES ('2026-10-09','한글날');
INSERT INTO holidays (date, name) VALUES ('2026-12-25','성탄절');

-- ---------------- 지하철역 (line_color: 1호선 #0052A4, 2호선 #00A84D, 5호선 #996CAC, 9호선 #BDB092, 김포골드라인 #A17800) ----------------
-- 김포골드라인
INSERT INTO stations (station_id, name, line, line_color, lat, lng, synced_at) VALUES ('KG01','구래','김포골드라인','#A17800',37.6434,126.6273,now());
INSERT INTO stations (station_id, name, line, line_color, lat, lng, synced_at) VALUES ('KG02','마산','김포골드라인','#A17800',37.6383,126.6499,now());
INSERT INTO stations (station_id, name, line, line_color, lat, lng, synced_at) VALUES ('KG03','장기','김포골드라인','#A17800',37.6448,126.6782,now());
INSERT INTO stations (station_id, name, line, line_color, lat, lng, synced_at) VALUES ('KG04','운양','김포골드라인','#A17800',37.6517,126.6962,now());
INSERT INTO stations (station_id, name, line, line_color, lat, lng, synced_at) VALUES ('KG05','걸포북변','김포골드라인','#A17800',37.6300,126.7116,now());
INSERT INTO stations (station_id, name, line, line_color, lat, lng, synced_at) VALUES ('KG06','사우','김포골드라인','#A17800',37.6210,126.7198,now());
INSERT INTO stations (station_id, name, line, line_color, lat, lng, synced_at) VALUES ('KG07','풍무','김포골드라인','#A17800',37.6127,126.7327,now());
INSERT INTO stations (station_id, name, line, line_color, lat, lng, synced_at) VALUES ('KG08','고촌','김포골드라인','#A17800',37.6013,126.7718,now());
INSERT INTO stations (station_id, name, line, line_color, lat, lng, synced_at) VALUES ('KG09','김포공항','김포골드라인','#A17800',37.5620,126.8008,now());
-- 5호선
INSERT INTO stations (station_id, name, line, line_color, lat, lng, synced_at) VALUES ('L501','김포공항','5호선','#996CAC',37.5624,126.8013,now());
INSERT INTO stations (station_id, name, line, line_color, lat, lng, synced_at) VALUES ('L502','송정','5호선','#996CAC',37.5614,126.8120,now());
INSERT INTO stations (station_id, name, line, line_color, lat, lng, synced_at) VALUES ('L503','마곡','5호선','#996CAC',37.5602,126.8257,now());
INSERT INTO stations (station_id, name, line, line_color, lat, lng, synced_at) VALUES ('L504','여의도','5호선','#996CAC',37.5216,126.9243,now());
INSERT INTO stations (station_id, name, line, line_color, lat, lng, synced_at) VALUES ('L505','마포','5호선','#996CAC',37.5395,126.9458,now());
INSERT INTO stations (station_id, name, line, line_color, lat, lng, synced_at) VALUES ('L506','공덕','5호선','#996CAC',37.5443,126.9516,now());
INSERT INTO stations (station_id, name, line, line_color, lat, lng, synced_at) VALUES ('L507','충정로','5호선','#996CAC',37.5600,126.9637,now());
INSERT INTO stations (station_id, name, line, line_color, lat, lng, synced_at) VALUES ('L508','서대문','5호선','#996CAC',37.5658,126.9668,now());
INSERT INTO stations (station_id, name, line, line_color, lat, lng, synced_at) VALUES ('L509','광화문','5호선','#996CAC',37.5712,126.9768,now());
INSERT INTO stations (station_id, name, line, line_color, lat, lng, synced_at) VALUES ('L510','종로3가','5호선','#996CAC',37.5715,126.9918,now());
-- 2호선
INSERT INTO stations (station_id, name, line, line_color, lat, lng, synced_at) VALUES ('L201','당산','2호선','#00A84D',37.5343,126.9025,now());
INSERT INTO stations (station_id, name, line, line_color, lat, lng, synced_at) VALUES ('L202','홍대입구','2호선','#00A84D',37.5571,126.9245,now());
INSERT INTO stations (station_id, name, line, line_color, lat, lng, synced_at) VALUES ('L203','신촌','2호선','#00A84D',37.5551,126.9368,now());
INSERT INTO stations (station_id, name, line, line_color, lat, lng, synced_at) VALUES ('L204','시청','2호선','#00A84D',37.5657,126.9772,now());
INSERT INTO stations (station_id, name, line, line_color, lat, lng, synced_at) VALUES ('L205','을지로입구','2호선','#00A84D',37.5660,126.9826,now());
-- 9호선
INSERT INTO stations (station_id, name, line, line_color, lat, lng, synced_at) VALUES ('L901','김포공항','9호선','#BDB092',37.5622,126.8010,now());
INSERT INTO stations (station_id, name, line, line_color, lat, lng, synced_at) VALUES ('L902','당산','9호선','#BDB092',37.5340,126.9020,now());
INSERT INTO stations (station_id, name, line, line_color, lat, lng, synced_at) VALUES ('L903','여의도','9호선','#BDB092',37.5218,126.9240,now());
INSERT INTO stations (station_id, name, line, line_color, lat, lng, synced_at) VALUES ('L904','노량진','9호선','#BDB092',37.5140,126.9420,now());
-- 1호선
INSERT INTO stations (station_id, name, line, line_color, lat, lng, synced_at) VALUES ('L101','서울역','1호선','#0052A4',37.5547,126.9707,now());
INSERT INTO stations (station_id, name, line, line_color, lat, lng, synced_at) VALUES ('L102','시청','1호선','#0052A4',37.5647,126.9770,now());
INSERT INTO stations (station_id, name, line, line_color, lat, lng, synced_at) VALUES ('L103','종각','1호선','#0052A4',37.5702,126.9830,now());
