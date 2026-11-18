# 탈때야(TDY) v3 디자인 시스템 — 프로토타입 기준

원본: `docs/prototype.html` (단일 HTML, 화면 20개, 템플릿 함수 `V.*`). **색·치수·문구는 프로토타입 CSS/HTML 값을 그대로 옮긴다.**
가짜 지도(도로 div)만 TMAP 으로 대체하고, 핀·버스 마커·내 위치 스타일은 그대로 HTML 마커로 올린다.

## 1. 토큰 (`frontend/src/styles/tokens.css`)
```css
:root{
  --primary:#4472B8; --navy:#10294E; --sub:#5A6B86; --cap:#66769A; --body:#35496B;
  --line:#C9D4E6; --line2:#E8EDF5; --surf:#F7F7F7; --surf2:#DCE3F0; --map:#D4E8FA;
  --accent:#FFBE87; --accent-soft:#FFDEB3;         /* 예측 좌석·강조 */
  --ok:#7A8771; --ok-soft:#C0D4B6;                 /* 여유·성공 */
  --warn-soft:#FCD1D1; --danger:#C8464E;           /* 만석 임박·통제 배너 */
  --mint:#B0E6E6; --chk-border:#B8C5DA;
  --route-red:#E8352B; --route-green:#3CB44B; --route-blue:#3D5BAB; --route-yellow:#F2B705;
  --font:'Noto Sans KR',system-ui,-apple-system,sans-serif;
  --shadow-card:0 1px 3px rgba(16,41,78,.06); --shadow-float:0 6px 18px rgba(16,41,78,.28),0 0 0 1px rgba(16,41,78,.08);
  --shadow-sheet:0 -8px 30px rgba(16,41,78,.16);
}
```
앱 배경 흰색(`#fff`), 회색 화면 `.gray` = `--surf`, 지도 화면 = `--surf2`. 폰트 Noto Sans KR 400/500/700/800 (Google Fonts).
**PC 브라우저 전용 레이아웃** (`App.vue`, `styles/desktop.css`, 최소 폭 760px): `[내비 레일 84px] [패널 420px] [지도 스테이지]`.
화면이 좁으면(노트북, 윈도우 배율 125~200%) 패널·레일을 줄인다 — 가로 1440px 미만 패널 380px, 1180px 미만 패널 340px·레일 68px, 960px 미만 패널 320px. 세로 680px 이하면 레일 간격을 줄이고 520px 이하면 레일 글자를 숨긴다.
- 레일(`NavRail.vue`): 로고, 홈·지도·길찾기·내 루틴(이례상황 배지)·스케줄러·즐겨찾기, 하단 설정·로그인/사용자. 폰의 햄버거 드로어를 대신한다 (`.menu-fab`·`.drawer`·`.scrim` 은 숨김).
- 패널: 홈·검색·경로 목록·정류장/역/노선 상세·루틴·스케줄러·설정·로그인 등 "목록형" 화면. 기존 `.scr`(absolute inset 0) 그대로 패널을 채운다.
- **네이버 지도 PC 형태**: 검색은 패널 맨 위 검색창(`views/web/WebSearchPanel.vue`, `/`)에 바로 입력 — 결과가 패널에 종류별로 뜨고, 장소는 패널 카드(출발지로/도착지로), 정류장·역·노선은 패널에 상세. 입력 전에는 바로가기·오늘의 이례상황·최근 검색. 길찾기는 `views/web/WebDirectionsPanel.vue`(`/directions`) — 출발·도착 칸에 바로 입력. 레일: 검색·길찾기·내 루틴·스케줄러·즐겨찾기. 패널 오른쪽 가장자리 탭으로 패널 접기/펼치기.
- 스테이지: `MapView` 가 항상 떠 있다. **지도 위 검색바와 아래 정류장 시트(앱용)는 숨김** — 지도에서 정류장을 누르면 패널에 정류장 상세가 열린다. 플로팅 버튼은 오른쪽, 이례상황 팝업은 왼쪽 아래 400px 카드. 자체 지도를 가진 화면(라우트 `meta.stage` — 장소 선택·경로 지도·이례상황 지도·노선 지도·일정 지도)은 패널을 접고 스테이지 위에 덮어 뜨며, 그 `.hdrbar`/`.sheet` 도 왼쪽 위/아래 440px 카드로. `/map` 은 패널을 접고 지도만.
- 지도가 항상 떠 있으므로 검색/장소에서 넘긴 `map.focus` 는 `MapView` 가 watch 로 받아 이동한다. 패널 접힘/펼침으로 지도 폭이 바뀌면 `TmapContainer` 가 ResizeObserver 로 `map.resize()`.
- 모바일(폰) 레이아웃은 더 이상 지원하지 않는다 (960px 미만은 안내 문구). PWA 메타·안드로이드 빌드 설정은 남아 있으나 PC 기준으로 유지한다.
- **예외: 익명 메신저(`/chat`)** — 정류장에 서서 폰으로 쓰는 화면이라 좁은 폭을 지원한다. `App.vue` 가 `/chat` 에서 `body.chat-route` 를 붙이고, `styles/desktop.css` 의 `@media (max-width:959px)` 에서 안내 문구를 빼고 레일·스테이지를 숨겨 패널이 화면 전체를 쓴다(높이 `100dvh` 로 키보드가 입력창을 가리지 않게). 960px 이상 PC 에서는 평소대로 420px 패널 안에 들어간다.

## 2. 공통 컴포넌트 (프로토타입 클래스 → Vue 컴포넌트)
| 프로토타입 | 컴포넌트 | 치수 |
| --- | --- | --- |
| `.hdr` + `h1` | `TopBar` | h1 22px/800, letter-spacing -.4px, 뒤로 버튼 44×44 |
| `.btn.p/.s/.o` | `TdyButton variant=primary\|secondary\|outline` | 높이 54, radius 14, 15px/700 |
| `.inp` `.field` | `TdyInput` | 높이 52, radius 12, border 1.5px line, focus primary+surf, `.err` 빨강 |
| `.card` | `TdyCard` | radius 18, padding 14 16, shadow-card |
| `.badge.red/green/blue/yellow` | `RouteBadge` | padding 5 10, radius 8, 14px/800, `dim` 55% |
| `.pill` | `Pill` | padding 4 9, radius 999, 11px/700 |
| `.pred` | `PredictSeat` | accent-soft 배경, b 18px/800 |
| `.toggle` | `TdyToggle` | 44×26, on = primary |
| `.chk` | `Checkbox` | 22×22 radius 6 |
| `.day` / `.daymini` | `DayChips` / `DayMini` | 44 원형 / 22 원형 |
| `.sheet` `.handle` | `BottomSheet` | radius 24 24 0 0, max-height 70%, 핸들 40×4 |
| `.drawer` `.scrim` | `SideDrawer` | 폭 300, 슬라이드 애니메이션 |
| `.toast` | `useToast` | navy pill, 1.8초 |
| `.srow` `.bx` | `SearchRow` | 높이 56, 좌측 36×36 박스 |
| `.steps` | `StepIndicator` | 비밀번호 찾기 3단계 |
| `.msg` `.msg.me` | `ChatBubble` | 4 16 16 16 / 내 글 primary |
| `.dark-note` `.nb` | `NotificationCard` | 반투명 흰 카드 (알림 화면 네이비 배경 위) |
| `.pin` `.stn` `.busmk` `.meloc` `.floatbtn` | `MapMarkers` (TMAP iconHTML) / `FloatButton` 48×48 radius 14 | |

노선 배지 색: `typeGroup EXPRESS`(광역·직행·급행·공항·시외) → red, `간선` → blue, `지선·일반·마을·농어촌` → green, `순환·따복` → yellow, 심야 → blue.
좌석 상태(`seatStatus`): 예측 ≤3 "만석 임박" warn-soft · ≤10 "여유 적음" accent-soft · 그 외 "여유 있음" ok-soft. 좌석 막대: 정원 45 기준 navy(현재) 위에 accent(예측).

## 3. 화면 (1 화면 = 1 파일, `frontend/src/views/`)
| 프로토타입 | 파일 | 라우트 | 핵심 |
| --- | --- | --- | --- |
| home | `HomeView.vue` | `/` | 첫 화면. 좌상단 메뉴 플로팅(다른 화면과 같은 자리), 우상단 로고(`public/brand/tdy-icon.png` 30px)+TDY 탈때야. 연한 하늘색 지도 느낌 배경, 하단에 "앉아서 가는 광역버스" 헤드라인 + 카드 3개 — 길찾기(`/search`), 루틴 등록(`/routines/new`, 비회원은 로그인으로), 스케줄러(준비 중 토스트) + "지도에서 주변 정류장 보기"(`/map`) |
| main | `MapView.vue` | `/map` | TMAP 전체화면, 좌상단 메뉴 플로팅 + 검색바, 우측 내 위치·정류장 표시/숨기기·지도 연하게 버튼, 하단 2단 시트 — 접힘(기본): 정류장 이름(16px/700)+번호 pill+경유 노선 유형 칩(광역/공항/간선/지선/일반/마을/심야, 배지 색) / 펼침: 대표 버스 카드(내 루틴 노선 칩, 현재/예측 2칸)+"정류장 상세 보기". 헤더 탭 또는 위/아래 드래그(30px)로 토글. 정류장 핀 탭 → 선택, 다시 탭 → 상세. 지하철역 마커. "지도에 항상 표시"가 켜진 루틴의 경로 전체(도보 점선 → 버스/지하철, 카카오 형상 스냅샷)와 "루틴명 출발/도착" 핀을 항상 그림. 스케줄러 일정도 출발 시각이 지나지 않은 것(오늘 이후)은 경로와 "일정 제목 출발/도착" 핀을 그림(로그인 불필요). 둘 다 우측 "루틴·일정 경로" 플로팅 버튼으로 전체 숨김(`localStorage tdy.showRoutines`) — 그릴 루틴·일정이 없으면 버튼도 없음. 선택 정류장을 지나는 루틴 노선이 있으면 그 경로의 탑승·하차 핀과 버스 마커 추가 |
| drawer | `SideDrawer.vue`(컴포넌트) | — | TDY 로고, 사용자/비회원, 로그인·즐겨찾기·루틴·알림 미리보기, 하단 설정 |
| search | `SearchView.vue` | `/search` | 검색 입력, 출발/도착 필드 + 스왑, 경로 찾기 버튼, 최근 기록/검색 결과, 출발·도착 선택 모드("지도에서 직접 찍기") |
| place | `PlaceView.vue` | `/place` | 지도 + 시트(장소 배지·주소·주변 정류장 칩·출발지로/도착지로·지도에서 직접 찍기), 핀 모드(지도 클릭한 자리에 핀, 역지오코딩 안내, 이 위치를 출발지/도착지로) |
| routes | `TransitRoutesView.vue` | `/transit` | 출발/도착 요약, "내 경로에 통제 있음" 빨간 배너 → 경로 지도, 경로 카드(총 시간·도착·환승·태그·구간 막대·구간 세로 목록(한 줄에 구간 하나: 색 마커·문구·예측 좌석) + 버스 구간 노선 묶음 칩(대표 진하게, 탭하면 대표 전환)·"지도에서 보기" outline 버튼), 버스 시작 경로 먼저 → 구분선 → 지하철 시작, 놓친 버스 안내 카드 |
| transitmap | `TransitMapView.vue` | `/transit/map/:index` | 선택 경로를 TMAP 에 표시 — 도보 회색 점선, 버스 노선색 실선, 지하철 호선색 실선, 출발/도착/탑승·하차 핀, fitBounds. 하단 시트에 구간 세로 목록 + "경로 목록으로". 스토어의 itineraries[index] 사용(재조회 없음). 그리기 공통은 `composables/useItineraryDraw.js` |
| schedules | `SchedulesView.vue` | `/schedules` | 스케줄러(계정별 서버 저장 `stores/schedule.js` → `/api/schedules`, **로그인 필요** — `/schedules/*` 전부 requiresAuth). 오늘부터 14일 날짜 띠(일정 있는 날 점) + 그날 일정 카드(출발 시각·제목·출발→도착·구간 막대·"지도에서 보기"). 그날 `/incidents?date=` 중 일정 경로의 버스 노선에 걸린 것은 "이 일정 경로에 이례상황 있음" 칩 |
| schedule-edit | `ScheduleEditView.vue` | `/schedules/new`, `/schedules/:id` | ① 제목·날짜(date)·출발 시각(time) ② 출발/도착(루틴과 같은 PlacePickerSheet) ③ `/transit/routes`(departAt=날짜+시각)로 후보 → 하나 선택 → 저장 후 바로 지도 |
| schedule-map | `ScheduleMapView.vue` | `/schedules/:id/map` | 저장된 경로 + 그날 이례상황 전체(종류별 색 토글은 지도 메인 설정 공유). 하단 시트에 영향 칩 + 구간 목록 |
| (이례상황 표시 규칙) | `utils/incidents.js` | — | 종류 묶음 4개(집회·시위 빨강 / 행사·통제 주황 / 사고 보라 / 공사 회청) — 지도 "이례상황 종류별로 보기" 토글(`localStorage tdy.incidentColors`, 켜면 범례). 경로 카드·루틴 카드의 "이 경로에/이 루틴에 이례상황 있음" 칩은 탑승 구간(승차~하차 순번)과 겹칠 때만 (`impactsForItinerary`, 서버 `Routine.incidents`). 드로어 "내 루틴"에 이례상황 걸린 루틴 수 배지 |
| routemap | `IncidentMapView.vue` | `/transit/incident/:id` | 지도에 통제 범위 표시 + 영향 노선·구간·우회 안내 |
| stopdetail | `StopDetailView.vue` | `/stops/:id` | 제목 "{정류장} 정류장" + 지역·번호·방면, 즐겨찾기 별, 필터 칩(전체/광역버스/일반버스), 갱신 버튼, 메신저 바로가기(새 글 n), 버스 행 카드(노선당 1행: 현재→예측, 만석 경고+대안. `status:"NO_BUS"` 행은 "도착정보 없음"(navy 14px/700) + "접근 중인 버스 없음 · 차고지 대기 중일 수 있어요", 좌석 줄 없음, 맨 뒤) |
| station | `StationDetailView.vue` | `/stations/:id` | 호선 배지, 도착 목록, 주변 정류장 |
| routemap2 | `RouteMapView.vue` | `/routes/:id/map` | 노선 한 개의 전체 경로: 노선색 선 하나 + 선 안 진행 방향 화살표(TMAP Polyline direction), 정류장 핀, 실시간 버스 마커(SSE), 기점·종점 핀. 노선 상세 헤더의 지도 아이콘으로 진입 |
| routedetail | `RouteDetailView.vue` | `/routes/:id` | 배지+지역/유형/방면, 기점⇄종점·첫차·정류장 수·운행 대수, 탑승 정류장 요약(현재/예측), 정류장 타임라인(버스 위치·좌석), 정류장 탭 → 탑승 정류장 변경 |
| messenger | `MessengerView.vue` | `/chat` · `/chat/:stopId` | 두 모드 — `/chat` 내 주변(100m 안 정류장 칩 + "전체"), `/chat/:stopId` 그 정류장(검색·지도의 게시판 아이콘으로 진입, 100m 밖이면 읽기 전용). **"전체" 탭은 100m 안 정류장들의 글을 모아 보는 읽기 전용** — 입력·원탭 비활성, 글은 정류장 칩을 고른 뒤 그 정류장에만 올라간다.
**같은 이름 정류장**: 칩은 **이름으로 묶는다** — `구로구청` 칩 하나를 누르면 아래에 그 이름의 정류장들이 `번호 · 방면 · 거리/글 수` 한 줄씩 펼쳐지고(아코디언), 고르면 그 **정류장 id** 로 필터가 바뀐다. 묶인 칩에는 지금 고른 방면을 짧게 덧붙인다(`구로구청 · 구로고등학교`). 이름이 하나뿐인 정류장은 예전처럼 칩을 바로 누른다. 이름은 묶기·표시에만 쓰고 조회·작성은 언제나 id 기준.
**100m 밖에서 열어 본 정류장**(게시판 아이콘으로 들어온 곳)은 주변 목록에 없어 칩 드롭다운으로 방면을 고를 수 없으므로, 목록 맨 위 안내 줄에 방면을 붙인다 — `구로구청 → 구로고등학교 · 글은 24시간 뒤 사라져요` (`GET /stops/{id}?withDirection=true`). 100m 안의 정류장은 지금처럼 칩 드롭다운으로 고른다.
말풍선의 **정류장 태그는 "전체" 탭에서만** 붙인다 — 정류장을 하나 골랐으면 모든 글이 그 정류장 것이라 태그가 군더더기다(위 칩과 입력 안내가 이미 어느 정류장인지 알려 준다).
말풍선 태그·입력 안내처럼 한 줄로 써야 하는 곳은 **방면**을 덧붙인다 — `구로구청 → 구로고등학교` (사람은 번호가 아니라 방향으로 정류장을 가린다). 방면은 서버가 주는 "다음 정류장" 이름(`GET /stops?withDirection=true`)이고, 종점처럼 다음 정류장이 없으면 정류장 번호로 떨어진다(`구로구청 17111`). 이름이 하나뿐이면 아무것도 붙이지 않는다.
칩·말풍선 태그·입력 안내에 적용하고, 헤더 거리 칩은 제목이 밀리지 않게 이름만 짧게(툴팁에 방면 전체). 칩 툴팁에는 `방면 · 정류장 번호 · 거리`. 거리 칩, 24시간 안내, 말풍선, **원탭 메시지**(`QuickMessages.vue`, 가로 스크롤, 이모지 없음 — **문구는 서버가 준다** `GET /chat/templates`: "정류장에 사람이 많아요/한산해요" 는 어디서나, 광역버스(`typeGroup=EXPRESS`)가 서는 정류장에서는 "만석이에요/줄이 길어요/방금 지나갔어요" 가 더 붙고 그 정류장의 광역 노선 바텀시트에서 노선을 고르면 "{번호}번 {문구}" 가 된다. **누르면 바로 보내지 않고 입력창에 문구를 넣는다** — 그대로 보내도 되고 덧붙여 써도 된다) + 입력(100m 밖/비회원 비활성). 레일에 "메신저" 항목
**참여 피드백·신뢰도**(API.md §12-1): 말풍선마다 경과 시간을 **크게**("3분 전", 1분마다 갱신, 정확한 시각은 툴팁) + **👍 도움됐어요** 버튼(`thumb`/`thumbOn` 아이콘, 누르면 채워지고 한 번 더 누르면 취소, 내 글에는 수만). 종류별 유효시간(통과 3분·좌석 5분·혼잡도 10분·자유글 24시간)이 지나면 말풍선 전체를 흐리게(opacity .55) + `지난 정보` 회색 pill, 👍 버튼 비활성. 작성자 신뢰도 80~100 은 닉네임 옆 ✓(`check`, `--ok` 색), 30~49 는 말풍선 자리에 "눌러서 보기" 버튼(눌러야 펼쳐짐). 입력창 위에 **종류 칩 둘**(`일반글 · 정보글`, 서버가 주는 목록, 기본 "일반글") — 직접 쓴 글의 유효시간을 정하고, 정보글을 고르면 옆에 "10분 뒤 '지난 정보'가 돼요" 를 띄운다. 원탭 문구를 누르면 그 문구가 입력창에 들어가면서 종류가 정보글로 바뀐다. 입력 위에 참여 상태 한 줄(`이번 주 제보 n건 · n명에게 도움 · 광고 제거까지 👍 n개`, 제재 중이면 `--danger` 색). 신뢰도 0~29·자유글 한도 초과면 입력창만 비활성(원탭은 그대로) |
| login/signup/reset | `LoginView` `SignupView` `ResetView` | `/login` `/signup` `/reset` | 프로토타입 문구 기준, 간소화: 비밀번호는 "비밀번호 입력"(공백 없이 비어 있지 않으면 OK) + 확인 일치만 검사(규칙 칩·약관 블록 없음, `agreeLocation:false` 전송), 중복 확인, 3단계 스텝 |
| settings | `SettingsView.vue` | `/settings` | 계정(닉네임 변경 인라인, 아이디, 비밀번호 변경 폼), 알림 토글 3개, 위치 권한 상태, 예측 안내 링크, 로그아웃·회원탈퇴(확인) |
| howpred | `HowPredictView.vue` | `/about/prediction` | 정적 설명 + `/predictions/about` |
| favorites | `FavoritesView.vue` | `/favorites` | 정류장(도착 3건)·노선·장소 3그룹, 편집 모드(삭제·순서), 실행취소 토스트 |
| routines | `RoutinesView.vue` | `/routines` | 상단 "루틴 경로를 지도에 항상 표시 — 모두 켜기/끄기" 행, 카드: 이름·지도 표시 버튼(아이콘, 루틴별)·알림 토글, 출발 장소→도착 장소, 희망 시각, 선택 경로마다 한 줄(첫 구간 노선 칩 + "1004 · 환승 0회 · 51분"), 알림 시각, 요일 미니칩 |
| routineadd | `RoutineEditView.vue` | `/routines/new` `/routines/:id` | ① 출발/도착 장소(PlacePickerSheet: 장소·정류장·역 검색, 즐겨찾기, 내 위치) → "경로 찾기"(`/routines/candidates`) ② 후보 경로 카드 체크(여러 개), 버스 시작 먼저·지하철 시작은 구분선 아래 "임시", 체크된 경로의 버스 구간에서 탈 노선 체크(LegList selectMode) 체크된 경로의 버스 구간 "+ 노선 추가"(같은 승·하차 정류장을 지나는 다른 노선, 칩으로 추가) ③ 이름·희망 탑승·도보 보정(±분)·알림 여유·예상 알림(경로별 출발 시각, ★ 기본 대상)·요일·토글(지도에 항상 표시 포함) |
| notification | `NotificationView.vue` | `/notification/:routineId` | 네이비 배경, 날짜/큰 시각, 통합 카드(루틴명·갱신, "10분 내 출발하세요", 진행 위치, 현재/예측, 대안 추천, 정류장 보기/출발했어요), 탑승 확인 카드. 경로 칩(요약) → 오늘만 대상 경로 변경, 대상 경로의 첫 버스 구간 노선 칩 → 노선 변경. 지하철 시작 경로는 "시간표 기준" 안내 |

## 4. 동작 규칙
- 비회원: 조회 전부 가능. 루틴·즐겨찾기·메신저 글쓰기·설정은 `requireLogin` → 토스트 "로그인이 필요해요" → 로그인 후 원래 화면 복귀.
- 지도 메인 첫 진입: GPS → 주변 정류장 중 가장 가까운 것을 선택 정류장으로. 검색에서 돌아오면 focus 지점.
- 정류장 핀: 화면 범위(줌)에 맞춘 반경으로 조회(300~3000m), 줌 13 미만이면 숨기고 토스트 안내. 내 위치 버튼 아래 "정류장 표시/숨기기" 플로팅 버튼(설정은 브라우저에 기억).
- 지도 연하게: TMAP 래스터 타일은 라벨이 구워져 있어 숨길 수 없으므로 "지도 연하게" 플로팅 버튼(정류장 버튼 아래, 아이콘 `mapDim`)으로 `.tmap-root.tiles-dim img` 에 saturate/contrast 필터만 건다(HTML 마커는 선명). `localStorage tdy.dimMap`.
- 이례상황: 지도에 kind 별 아이콘(MapMarkers) + 영향 범위(`IncidentLayer` — 캔버스 한 장에 원·행진 버퍼·폴리곤을 한 번에 채워 겹쳐도 투명도가 같음, 테두리 없음, 붉은색 22%). 영향 노선 카드엔 "통제 있음" 칩. 알람 시각은 바꾸지 않는다.
- 지도 드래그: 지도 밖에서 손을 떼도 드래그가 끝나도록 `TmapContainer` 가 window mouseup/touchend 를 받아 지도에 합성 mouseup 을 보낸다.
- 하차 알림: 루틴 phase DEPARTED 이후 앱이 켜져 있으면 GPS 감시, 대상 경로의 마지막 하차 지점 300m 이내 → 로컬 Notification "다음 정류장에서 내리세요". 환승 하차는 알리지 않음.
- 경로 출처: 카카오맵 REST(대중교통+도보). 장소 검색·역지오코딩·지도는 TMAP. 도보 시간 기본값은 카카오 값, 사용자는 ±분 보정만.
- 익명 메신저: 서버가 준 닉네임·아바타색 그대로. **내 글만 오른쪽 primary 말풍선, 남의 글은 전부 왼쪽** — 과거 글은 서버가 JWT 로 계산한 `mine`, 방금 쓴 글은 작성자에게만 오는 `/user/queue/chat` 사본(`mine:true`)으로 판단한다 (API.md §12).
- 메신저 글 순서는 **신뢰도와 상관없이 항상 최신순**이다. 신뢰도가 바꾸는 것은 쓸 수 있는 기능(자유글 한도)과 표시 방식(✓·접기)뿐이고, 점수는 화면에 보여 주지 않는다 (API.md §12-1).
- 메신저 화면 규칙: 글 읽기는 위치와 무관(정류장 모드는 GPS 를 기다리지 않고 바로 조회) · 위치 확인 중에는 "주변에 정류장 없음" 이라고 단정하지 않는다 · 새 글은 목록이 바닥 근처일 때만 따라 내려가고 내 글은 항상 내려간다 · 끊겼다 다시 붙으면 그사이 놓친 글을 다시 받아온다(읽던 위치 유지) · 화면을 떠나면 목록·주변 정류장을 비운다.
