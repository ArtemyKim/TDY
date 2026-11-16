# 변경 기록 (CHANGELOG)

새 항목은 맨 위에. 날짜 · 한 줄 요약 · 관련 파일. PR 머지 때 한 줄씩 추가한다.

## 작업 중 (미머지)
- 2026-11-16 · **익명 메신저 점검 수정 5건(나머지)** — ① 새 글이 와도 과거 글을 읽는 중이면 스크롤을 내리지 않음(내 글은 항상 내림) ② 재연결 시 끊긴 동안 놓친 글 다시 받아오기 ③ 메시지마다 하던 `/chat/stops/active` 재조회를 없애고 칩 수를 로컬에서 증가 ④ 화면을 떠날 때 목록·주변 정류장 비우기(다시 들어올 때 이전 위치 글이 보이던 문제) ⑤ 재연결 때 최신 토큰 사용 + 로그인·로그아웃 시 재연결
  · `composables/useStomp.js`(핸들러를 객체로, `beforeConnect`·`onReconnect` 추가) `stores/chat.js` `views/MessengerView.vue` / `docs/DESIGN.md`
- 2026-11-16 · **익명 메신저 점검 수정 3건** — ① 글 목록이 GPS 응답(최대 8초)을 기다리던 것을 분리(정류장 모드는 바로 조회) ② 위치 확인 중에 "주변에 정류장이 없습니다"라고 단정하던 안내를 "찾는 중"으로 ③ 같은 내용 60초 차단이 정류장을 구분하지 않아 옆 정류장에서도 막히던 것을 (사용자·정류장) 단위로
  · `ChatService.java` `ChatServiceRuleTest.java` / `views/MessengerView.vue` / `docs/API.md`
- 2026-11-16 · **익명 메신저 "내 글" 판정 수정** — 내가 쓴 글이 왼쪽/오른쪽을 오가던 문제. 브로드캐스트는 익명이라 닉네임·내용으로 추측하던 것을, 서버가 작성자에게만 보내는 `/user/queue/chat` 사본(`mine:true`)으로 바꿈. 내 글은 항상 오른쪽, 남의 글은 항상 왼쪽
  · `ChatController.java` / `composables/useStomp.js` `stores/chat.js` `views/MessengerView.vue` / `docs/API.md` `docs/DESIGN.md`
- 2026-11-14 · **스케줄러 일정 행에 수정·삭제 버튼** — 우클릭/꾹 누르기 메뉴에만 있던 수정·삭제를 행에 보이는 버튼(연필·휴지통)으로 꺼냄(메뉴는 그대로 둠). **경로를 안 고른 일정도 저장 가능**(저장 후 목록으로) · `SchedulesView.vue` `ScheduleEditView.vue` `utils/icons.js`
- 2026-11-14 · **스케줄러 계정별 서버 저장** — 브라우저(localStorage)에만 두어 로그아웃·계정 전환에도 남의 일정이 보이던 것을 고침. `schedules` 표(Flyway `V4__schedules.sql`) + CRUD API 🔒 + `/schedules*` 로그인 필요. 기존 화면·저장 구조는 그대로
  · `V4__schedules.sql` `Schedule.java` `ScheduleInput.java` `SchedulePlace.java` `ScheduleMapper.java/.xml` `ScheduleService.java` `ScheduleController.java` `SecurityConfig.java` / `api/schedule.js` `stores/schedule.js` `SchedulesView.vue` `ScheduleEditView.vue` `ScheduleMapView.vue` `ScheduleSyncView.vue` `router/index.js` / `docs/API.md` `docs/DB.md` `docs/DESIGN.md`
- 2026-11-14 · **원탭 메시지 정류장별 분기** — 일반 정류장은 혼잡도 2개, 광역버스 정차 정류장은 "만석이에요/줄이 길어요" 추가 후 그 정류장의 광역 노선을 바텀시트에서 골라 "{번호}번 {문구}" 즉시 전송. 이모지 제거. 노선은 `GET /stops/{id}` 의 `routes[].typeGroup === 'EXPRESS'` 로 판별(하드코딩 없음)
  · `QuickMessages.vue` `MessengerView.vue` `docs/DESIGN.md`
- 2026-11-14 · **익명 메신저 개편** — 필터 칩을 "내 위치 100m 안 정류장"으로, 원탭 메시지 버튼, 검색·지도 시트에 게시판 아이콘, 폰 폭 지원(`body.chat-route`), 서버 도배 방지(`CHAT_TOO_FAST`)·200자 제한·입력 보안 처리, `GET /chat/messages?stopIds=` 추가
  · `MessengerView.vue` `QuickMessages.vue` `ChatInput.vue` `stores/chat.js` `api/chat.js` `SearchRow.vue` `WebSearchPanel.vue` `MapView.vue` `NavRail.vue` `App.vue` `styles/desktop.css` `router/index.js` / `ChatService.java` `ChatController.java` `ChatMapper.java` `ChatMapper.xml` `TdyProperties.java` `ErrorCode.java` / `docs/API.md` `docs/DESIGN.md`

## v0.1 — 2026-11-13 · GitHub 첫 공유본 (PC 웹 버전)

### 들어 있는 기능
- **지도 (TMAP)**: 주변 정류장·지하철역, 선택 정류장 도착 정보, 대표 노선 형상 + 실시간 버스, 루틴 경로 표시 토글, 이례상황 마커·범위(원/행진 선)·종류별 색 토글·**시간대 필터**(전체/지금/오전/오후/저녁·밤)
- **검색·길찾기 (네이버 지도 PC 형태)**: 왼쪽 패널 상단 검색(장소·정류장·노선·역), 길찾기 패널, 카카오 대중교통 경로 후보 + 도보 형상
- **이례상황**: SPATIC(서울경찰청 교통정보센터) 집회·행사 공지 크롤링·파싱(행진은 카카오 도보 API 로 경유지 연결) + TOPIS 실시간 돌발. 노선·구간 영향 계산, 경로·루틴·스케줄러에 "이례상황 있음" 칩
  - 오늘 글을 못 찾을 때 대비: `spatic-fixed-seq` / `spatic-local-html` 설정, 서버 폴더 `spatic_today.html`, 내장 사본(11/10)
- **이례상황 우회 경로 추천**: 걸리지 않는 경로를 앞에 두고 "우회 추천" 태그, 후보가 전부 걸리면 근처 지하철역 경유 우회 경로 추가 (`DetourPlanner`)
- **루틴**: 출발·도착·요일·희망 탑승 시각, 경로 여러 개 스냅샷, 출발 알림·탑승 확인 푸시(VAPID), 루틴별 이례상황 칩, 지도 표시 토글
- **비상 알림**: 키보드 **A·S·D 동시 입력** → 선택 루틴 출발 알림 즉시(푸시, 안 오면 로컬 알림 하나) + 알림음·진동 + 알림 화면 (`useAlarmHotkey`, `useEmergencyAlarm`)
- **스케줄러 (시연용, 브라우저 저장)**: 월간 달력, 날짜별 일정, 우클릭/길게 누르기 메뉴, 설정 행 폼(색·출발·도착·날짜·시각·경로·미리 알림·출발 알림), **Google 캘린더 가져오기**(`/schedules/sync`, OAuth 클라이언트 ID 필요 — `frontend/README.md` 6절)
- **좌석**: 현재 좌석/총 좌석(차종별 15·29·45·70석) 표시 — 정류장·노선·알림 화면
- **배치 실행**: `setup.bat`(처음) / `start.bat`(빌드 + java -jar, 로그 MS949) / `stop.bat`

### 알려진 문제 · 남은 일
- 공공데이터 API **일일 호출 한도** 초과 시 실시간 버스가 비고 "운행 중 0대" (운영계정 신청 또는 PC 마다 다른 키 권장)
- 루틴을 **수정**해도 "오늘 이미 보냄" 기록이 남아 바뀐 시각에 알림이 다시 가지 않음 (`routine_daily` 초기화 필요 — 미반영)
- SPATIC 오늘 글 **자동 탐색이 실패**하는 PC 가 있음. 로그의 `[SPATIC] 탐색 기록` 줄로 원인 확인 필요
- SPATIC·TOPIS 중복 집회 정리, 외부 접속(https), PWA 아이콘 교체 — 미정
- 지도 조작감(커서 기준 확대, 확대 애니메이션), 고배율 화면 레이아웃 — 피드백 받음, 미반영. 지도 SDK 를 카카오로 바꾸는 안 검토 중
- 스케줄러 알림은 설정값만 저장(실제 발송 없음). 일정은 브라우저(localStorage)에만 저장
- Vite dev 서버 기준. 운영 빌드·배포 절차 없음
