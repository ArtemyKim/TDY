# 변경 기록 (CHANGELOG)

새 항목은 맨 위에. 날짜 · 한 줄 요약 · 관련 파일. PR 머지 때 한 줄씩 추가한다.

## 작업 중 (미머지)
- 2026-11-14 · **원탭 메시지 정류장별 분기** — 일반 정류장은 혼잡도 2개, 광역버스 정차 정류장은 "만석이에요/줄이 길어요" 추가 후 그 정류장의 광역 노선을 바텀시트에서 골라 "{번호}번 {문구}" 즉시 전송. 이모지 제거. 노선은 `GET /stops/{id}` 의 `routes[].typeGroup === 'EXPRESS'` 로 판별(하드코딩 없음)
  · `QuickMessages.vue` `MessengerView.vue` `docs/DESIGN.md`
- 2026-11-14 · **익명 메신저 개편** — 필터 칩을 "내 위치 100m 안 정류장"으로, 원탭 메시지 버튼, 검색·지도 시트에 게시판 아이콘, 폰 폭 지원(`body.chat-route`), 서버 도배 방지(`CHAT_TOO_FAST`)·200자 제한·입력 보안 처리, `GET /chat/messages?stopIds=` 추가
  · `MessengerView.vue` `QuickMessages.vue` `ChatInput.vue` `stores/chat.js` `api/chat.js` `SearchRow.vue` `WebSearchPanel.vue` `MapView.vue` `NavRail.vue` `App.vue` `styles/desktop.css` `router/index.js` / `ChatService.java` `ChatController.java` `ChatMapper.java` `ChatMapper.xml` `TdyProperties.java` `ErrorCode.java` / `docs/API.md` `docs/DESIGN.md`
## v0.2 — 2026-11-13 · 실시간 인파 (서울시 실시간 도시데이터)
- 2026-11-18 · 기능: **챗봇 4단계 AI 연결 — 입력 문장을 로컬 AI(Ollama)로 이해** — 문장을 같은 PC의 Ollama(qwen3:4b)에 한 번 보내 기능·이름(노선·출발·도착·장소)만 받아 기존 흐름으로 보냄(경로는 입력 카드에 채우기만 · 버스는 번호/정류장 검색 · 이례상황은 장소로 거르기 · 루틴 브리핑 · 기능 안내). 한 낱말·AI 모름·Ollama 꺼짐은 키워드 규칙, 인사(안녕·고마워)는 바로 대답. AI 답은 코드 규칙으로 한 번 더 정리(`AssistantLlmClient`), 처음 보는 질문 30개 기준 기능 90%·값 80~87%. 정확도 측정 하네스 `AssistantLlmHarnessTest`(`-Dllm.harness=true` 일 때만, 질문 세트 5개) · `GET /api/assistant/understand`, `AssistantController`, `AssistantIntent`, `AssistantWindow.vue`, `stores/assistant.js`, `api/assistant.js`, `assistant/intent.js`, `docs/API.md` · 공용 파일은 API.md 줄 추가만
- 2026-11-17 · 변경: **챗봇 경로 찾기 입력을 한 카드로** — 출발(윗줄, 내 위치 가능)·도착(아랫줄)을 같이 입력 → 양쪽 후보를 한 번에 보여 주고(후보 1개면 자동 선택) 다 정해지면 경로 요약. 챗봇 하단 [← 이전]·[메뉴] 삭제 → 머리줄 오른쪽에 메뉴 아이콘, 창을 닫으면 대화 초기화, 메뉴 구분선 위 여백 확대 · `AssistantWindow.vue`, `stores/assistant.js`
- 2026-11-17 · 기능: **챗봇 3단계 루틴 브리핑** — 로그인 사용자의 루틴을 고르면(1개면 바로) 오늘 출발 시각 + 노선·호선을 간단히 요약(실시간이면 좌석·도착 문구, [이례상황 n건] 버튼 → 챗봇 안 목록, 조회 시각 + 새로고침. 로그인 안내 뒤 로그인하면 바로 브리핑. 챗봇 위 집 버튼 삭제, 아래 [처음으로] → [메뉴](지난 대화는 두고 메뉴만 다시 띄움)). 꺼짐·오늘 쉬는 요일 구분. 기존 루틴 API만 사용 · `AssistantWindow.vue`, `stores/assistant.js`, `flows.js`·`intent.js`
- 2026-11-17 · 기능: **챗봇 2-3 경로 찾기** — 출발·도착 입력(출발은 내 위치도) → 후보 고르기(역·정류장 DB 먼저, 없을 때만 장소 검색) → 경로를 찾아 간단 요약(소요 시간 + 노선·호선) + [길찾기에서 자세히 보기]. 비로그인 가능 · `AssistantWindow.vue`, `stores/assistant.js`, `flows.js`·`intent.js`
- 2026-11-17 · 기능: **챗봇 2-2 이례상황 조회** — 입력 키워드(집회·사고·통제 등)·기능 안내 버튼으로 오늘 이례상황 목록(장소 단어가 있으면 관련된 것만, 없으면 건수 안내 + [오늘 전체 보기]), 도착 카드에 "오늘 이 노선 이례상황 n건". 기존 이례상황 API(DB)만 사용 · `AssistantWindow.vue`, `stores/assistant.js`, `assistant/intent.js`·`flows.js`
- 2026-11-16 · 기능: **챗봇 2-1 버스·정류장 조회** — 정류장 이름·노선 번호 검색(DB 전용) → 노선/정류장 고르기 → 도착 카드(첫 차·다음 차, 광역은 실시간 잔여·AI 예측 좌석, 일반은 혼잡도, 조회 시각 + 새로고침). 도착은 고른 노선 1개만 실시간 등록 · `GET /api/assistant/arrival`, `AssistantService`, `AssistantWindow.vue`, `stores/assistant.js`
- 2026-11-16 · 기능: **챗봇(TDY 교통 도우미) 1단계** — 지도 우측 하단 아이콘 + 떠 있는 창, 대분류 4개(경로 찾기·버스·정류장 조회·루틴 브리핑은 기존 화면으로 연결), 기능 안내 5개, 이전·처음으로, 입력창 키워드 연결(후보가 여럿이면 버튼). 외부 API 호출 없음 · `GET /api/assistant/faq`, `resources/assistant/faq.json`, `domain/assistant/`, `components/assistant/AssistantWindow.vue`, `stores/assistant.js`, `assistant/flows.js`·`intent.js`, `App.vue`
- 서울시 주요 장소 **121곳 전체**를 30분마다 조회해 **"붐빔"인 곳만 이례상황 종류 "인파"(CROWD)** 로 지도에 표시
  - 장소 코드 POI001~POI140 을 차례로 조회 (이름 목록 불필요). 두 회차 연속 안 읽히는 번호는 없는 번호로 보고 그날은 건너뜀
  - 호출 수: 121곳 × 48회 ≈ 하루 5,800번. `citydata-poll-minutes`(간격), `citydata-daily-max-calls`(상한)로 조절
  - 붐빔 + 주변 도로 서행·정체 → "승차 혼잡 + 지연 가능", 붐빔 + 원활 → "승차 혼잡". 지연 분은 표시하지 않음
  - 영향 범위: 서울시가 그 장소에 묶은 정류장들을 덮는 원 (250~800m)
  - 인파는 **우회 추천에 쓰지 않음** (도로를 막는 이례상황만 경로를 바꿈)
- 파일: `batch/CitydataCollectJob`, `domain/incident/citydata/*`, 설정 `tdy.incident.citydata-*` (키가 비면 topis-key 사용)
- 확인 필요: 응답 필드 이름·장소 코드 조회는 서울시 안내 기준으로 작성 — 서버 로그 `[도시데이터] 장소 N곳 확인` 줄에서 N이 121 근처인지 확인
- 2026-11-13 · 기능: **카카오 톡캘린더 연동** — 스케줄러 일정을 톡캘린더에 등록·수정·삭제, 가져오기는 날짜·시각만(카카오가 제목·장소를 주지 않음). 키는 `application-local.yml` 의 `kakao-login-rest-key`·`kakao-login-client-secret`, 앱 멤버 계정만 사용 가능. 구글·카카오 공통 부분을 `calendarLink.js` 로 분리 · `V6__schedules_kakao.sql`, `KakaoLoginClient.java`, `POST /api/kakao/token`, `composables/useKcal.js`·`calendars.js`·`calendarLink.js`, `ScheduleSyncView.vue`
- 2026-11-13 · 기능: 스케줄러에서 만든 일정을 **구글 캘린더에 등록·수정·삭제**("Google 캘린더에도 등록" 토글). 권한 범위가 읽기 전용 → `calendar.events` 로 바뀌어 다시 동의 필요. 구글에서 가져온 일정 원본은 건드리지 않음 · `composables/useGcal.js`, `ScheduleEditView.vue`, `SchedulesView.vue`, `ScheduleSyncView.vue`
- 2026-11-13 · 수정: 캘린더 연동 화면을 다시 열면 일정을 읽지도 않고 "연결됨 · 일정이 없어요"로 보이던 문제 → "일정 불러오기" 버튼과 안내로 · `ScheduleSyncView.vue`
- 2026-11-13 · 기능: 스케줄러 일정을 브라우저 저장에서 **계정별 서버 저장**으로(다른 PC 에서도 같은 일정, 탈퇴 시 삭제). 예전 브라우저 일정은 처음 열 때 그 계정으로 옮김 · `V5__schedules.sql`, `domain/schedule/`, `/api/schedules`, `stores/schedule.js`
- 2026-11-13 · 수정: 스케줄러(`/schedules/*`)를 루틴·즐겨찾기처럼 로그인해야 들어가게 · `router/index.js`, `NavRail.vue`, `SideDrawer.vue`
- 2026-11-13 · 수정: 구글 캘린더 장소가 "이름, 주소" 형식이면 도착지를 못 찾던 문제(이름 → 주소 → 원문 순으로 검색), 장소 원문을 일정 수정 화면에 표시 · `ScheduleSyncView.vue`, `ScheduleEditView.vue`
- 2026-11-13 · Google 캘린더 로그인을 팝업에서 페이지 이동 방식으로 변경(팝업에서 토큰이 전달되지 않던 문제). 콘솔에 "승인된 리디렉션 URI" `…/schedules/sync` 등록 필요 · `ScheduleSyncView.vue`
- 2026-11-13 · 수정: PC 에서 정류장을 연달아 눌러도 왼쪽 패널이 처음 정류장에 머물던 문제(id 변경 시 다시 불러오기), 화장실 카드를 PC 에서 지도 왼쪽 아래 카드로 · `StopDetailView.vue`, `desktop.css`
- 2026-11-13 · WC 마커를 누르면 화장실 정보 카드(이름·종류·개방시간·주소·출처) 표시, 이례상황 팝업과 번갈아 열림 · `ToiletPopup.vue`, `MapMarkers.vue`, `MapView.vue`
- 2026-11-13 · 정류장 300m 안 공중·개방화장실 13,388곳(서울·경기)을 지도에 "WC" 토글로 표시, 같은 좌표는 묶어서 개수 표시 · `build_toilets.py`, `V4__toilets.sql`, `/api/toilets`, `MapMarkers.vue`, `MapView.vue`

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
