# 변경 기록 (CHANGELOG)

새 항목은 맨 위에. 날짜 · 한 줄 요약 · 관련 파일. PR 머지 때 한 줄씩 추가한다.

## 작업 중 (미머지)
- 2026-11-27 · 지도 메인의 **지하철역 마커(호선 번호 + 역 이름) 제거** — 지도 바탕에 이미 역이 그려져 있어 겹쳐 보였다. 주변 역 조회(`GET /stations`)도 지도 메인에서는 부르지 않는다. 역 상세는 검색으로 들어간다 · `views/MapView.vue` `stores/map.js`
- 2026-11-27 · 캘린더 연동 화면 정리 — **구글 OAuth 클라이언트 ID 입력칸을 없애고 서버 설정으로**(카카오와 같은 방식). `application-local.yml` 의 `tdy.api.google-client-id` → `/config/public` 의 `googleClientId`. 예전에 브라우저(localStorage `tdy.gcal.clientId`)에 넣은 값은 더 쓰지 않는다 · `TdyProperties.java` `ClientConfigController.java` `application.yml` `composables/useGcal.js` `views/ScheduleSyncView.vue` / `docs/API.md` `frontend/README.md`
- 2026-11-19 · **위젯·알림 화면을 시안대로** ("TDY 앱 · 메인 화면 시안수정본"의 잠금화면 위젯) — 카드 하나가 ① 출발 전 "n분 내 출발하세요" ② 출발~탑승 "n분 뒤 버스가 도착해요" ③ 탑승 시각 후 "타셨나요? [탔어요][못 탔어요]" 로 시간에 따라 바뀌고, 노선 배지·탑승 시각·좌석 칸 + **노선 띠**(승차 정류장과 앞 3정거장, 버스 아이콘). 시안과 달리 ①에서도 "출발 시각 · n정거장 전" 줄과 "○○ 도착" 글자를 뺐고(②처럼), **일반버스는 현재/예측 좌석 대신 혼잡도**. 시안에 없는 경로·탈 버스 칩, 이례상황 칩, 대안 추천·조언, 정류장 보기·출발했어요, "안 탔어요", 하단 안내는 뺐다(서버 `/target`·`/departed` 는 남김) · `views/NotificationView.vue` `api/routine.js` / `docs/API.md` `docs/DESIGN.md`
- 2026-11-19 · 검색 결과 정리 2건 — ① **번호로 검색하면 버스 정류장 묶음을 뺀다**("1004"·"2200-1"·"M4101" 같은 검색어 → 장소·버스 노선만) ② 정류장 이름 아래 줄을 **정류장 번호 대신 "○○ 방면"**으로(다음 정류장 이름, `/search` 가 `stops[].direction` 을 채운다. 종점처럼 모르면 비움) · `views/web/WebSearchPanel.vue` / `SearchService.java` `StopService.java` / `docs/API.md` `docs/DESIGN.md`
- 2026-11-19 · 스케줄러 **일정 이름만 있어도 저장** — 출발·도착·경로는 비워 두고 나중에 골라도 된다(이름을 비우고 도착지를 골랐으면 전처럼 "{도착지} 가기"). 경로가 없으면 저장 뒤 지도 대신 그날 목록으로. 목록은 장소가 하나도 없는 일정의 "출발지 없음 →" 줄을 그리지 않고, 일정 알림 푸시도 "? → ?" 대신 출발·도착 부분을 뺀다. 서버는 원래 장소·경로가 비어도 받았다 · `views/ScheduleEditView.vue` `SchedulesView.vue` / `ScheduleAlarmScheduler.java`
- 2026-11-19 · **루틴·스케줄러 경로 고르기 통일** — 두 화면이 같은 부품 `components/transit/RouteCandidates.vue` 를 쓴다: 정렬 칩(최소 시간·최소 환승·최소 도보), 카드에 "도보 n분", 지하철 시작 경로는 구분선 아래, 하나 고르면 나머지 카드는 45% 흐리게 잠기고 안내 줄(루틴: "한 개의 루틴은…", 일정: "한 개의 일정은 한 개의 경로만 가질 수 있습니다.")이 위에 붙으며 잠긴 카드를 누르면 깜빡임, 탈 수 있는 버스는 목록만, 카드 테두리·그림자도 같게. 스케줄러는 예전엔 다른 경로를 누르면 바로 바뀌었는데 이제 루틴처럼 먼저 해제해야 한다. 안내 줄 깜빡임이 화면 갱신(requestAnimationFrame)에 기대지 않게 바꿈
  · `components/transit/RouteCandidates.vue`(새 파일) `views/RoutineEditView.vue` `views/ScheduleEditView.vue` / `docs/DESIGN.md`
- 2026-11-19 · 수정: 이례상황 마커를 눌렀을 때 정보 카드의 **종류 배지가 늘 빨강**이던 것 → 지도 마커와 같은 **종류별 색**(집회·시위 빨강 / 행사·통제 주황 / 사고 보라 / 공사 회색 / 인파 초록) · `components/incident/IncidentPopup.vue`
- 2026-11-19 · 루틴 ②단계 **경로 카드끼리 확실히 구분** — 카드마다 테두리(`--line`)·조금 짙은 그림자·카드 사이 여백, 카드 안 요약과 구간 목록 사이 옅은 구분선. 고른 카드는 파란 테두리 + 옅은 파란 링. 안내 줄이 글자 중간에서 끊기지 않게(`keep-all`) · `views/RoutineEditView.vue`
- 2026-11-19 · **루틴 하나에 경로 하나** — 루틴 ②단계에서 경로를 하나 체크하면 나머지 카드는 흐리게 잠기고 **패널 안에 "한 개의 루틴은 한 개의 경로만 가질 수 있습니다." 안내 줄이 바로 뜬다**(스크롤해도 위에 고정, 잠긴 카드를 누르면 한 번 깜빡임 — PC 에서 토스트는 지도 쪽에 떠서 안 보였다). **탈 버스 선택을 없애고 목록만**("탈 수 있는 버스", 누를 수 없음) 보여 주며 저장은 구간의 우리 DB 버스 전부로(알림은 그중 먼저 오는 버스). **"+ 노선 추가" 삭제**. 예전에 경로를 여러 개 저장한 루틴은 수정할 때 첫 번째 경로만 체크해 두고, 일부만 골라 둔 탈 버스도 전부로 맞춘다. 서버·저장 형식은 그대로(수정하지 않은 기존 루틴은 저장된 경로대로 계속 알림)
  · `views/RoutineEditView.vue` `components/transit/LegList.vue` `api/route.js` / `docs/API.md` `docs/DESIGN.md`
- 2026-11-19 · **화면 정리 3건 (3차)** — ① 이례상황 패널: **종류별 색 안내를 위로, "지도에 표시" 버튼을 아래로** 바꾸고, 표시를 꺼도 **색 안내는 그대로** 둔다(버튼 색만 바뀐다). "종류별 색" 라벨 글자는 뺌 ② 최근 검색이 비었을 때 "최근 검색 기록이 없어요" 가 회색 바탕 왼쪽에 붙던 것 → 좌우 여백을 줘서 바탕 안에 자리 잡게 ③ **화면의 작은 회색 안내 문구 제거** — 메신저 입력창 아래 안내·종류 유효시간 문구·목록 머리의 "글은 24시간 뒤 사라져요"·접힌 글 설명, 루틴 ②③단계 안내 문단, 스케줄러 저장 안내·"시연용" 줄, 캘린더 연동 안내 문단, 마이페이지 위치 권한 설명, 비밀번호 재설정 안내, 경로 목록 이례상황 안내. **남긴 것**: 상태·빈 목록 문구(무엇이 왜 안 되는지), 토글 옆 한 줄 설명, "예측은 어떻게 계산되나요" 화면(설명이 그 화면의 내용)
  · `views/MapView.vue` `MessengerView.vue` `RoutineEditView.vue` `ScheduleEditView.vue` `SchedulesView.vue` `ScheduleSyncView.vue` `SettingsView.vue` `ResetView.vue` `TransitRoutesView.vue` `web/WebSearchPanel.vue` / `components/chat/ChatInput.vue` `ChatBubble.vue` `QuickMessages.vue` / `docs/DESIGN.md`
- 2026-11-19 · **화면 정리 7건 (2차)** — ① 레일의 즐겨찾기·마이페이지도 다른 메뉴처럼 **선택되면 파란 배경 + 흰 아이콘**(`star`·`user` 아이콘이 색 인자를 안 받아 어두운 아이콘이 깔리던 것을 함수형으로) ② 최근 검색의 노선 배지 색을 **검색 결과와 같은 기준**으로(기록에는 노선 객체가 없어 이름 뒤 유형 글자로 판정, `routeClass` 가 `광역·공항·시외·직행` 도 광역으로 본다) ③ 지도 왼쪽 위 **"카카오맵" 라벨 제거**(SDK 가 그리는 로고·축척은 그대로) ④ **익명 메신저 내 글 삭제** — `DELETE /chat/messages/{id}` 🔒(글쓴이만), 말풍선에서 "삭제 → 지울까요? 취소/지우기", 지우면 그 글의 👍 도 함께 지우고 `/topic/chat/deleted` 로 보고 있던 사람 화면에서도 사라진다 ⑤ 루틴 단계 화면 하단을 **[이전] [다음] 두 버튼**으로(1단계는 [취소]) ⑥ 경로 소요 시간을 **"2시간 19분"** 으로(`minText`, 루틴·스케줄러 경로 카드와 루틴 카드) ⑦ 루틴 **수정 ②단계에서 전체 경로**를 다시 찾아 보여 주고 저장해 둔 체크는 유지
  · `ChatMapper.java/.xml` `ChatService.java` `ChatController.java` / `views/RoutineEditView.vue` `ScheduleEditView.vue` `web/WebSearchPanel.vue` `MessengerView.vue` `components/chat/ChatBubble.vue` `components/common/Icon.vue` `NavRail.vue` `components/map/TmapContainer.vue` `components/routine/RoutineCard.vue` `stores/chat.js` `api/chat.js` `composables/useStomp.js` `utils/icons.js` `utils/format.js` `utils/time.js` `styles/base.css` / `docs/API.md` `docs/DESIGN.md`
- 2026-11-19 · **화면 정리 7건** — ① 지도 이례상황은 **지금 진행 중인 것만** 표시하고 **항상 종류별 색**으로 그린다. 패널에서 시간대 선택·"종류별 색 구분" 토글을 없애고, 왼쪽에 떨어져 있던 색 범례를 패널 안으로(위: 누르는 "지도에 표시" 버튼 / 아래: 읽기만 하는 회색 "종류별 색" 안내) ② 이례상황 팝업의 **영향 노선은 4개까지, 나머지는 "더보기…"** — 펼치면 목록 안에서만 스크롤해 접기·우회·출처가 계속 보인다(인파 하나에 137개가 나오기도 했다) ③ **닉네임 입력 제거** — 회원가입 칸과 마이페이지의 닉네임 변경을 없애고, 서버는 비어 오면 아이디를 닉네임으로 넣는다(메신저 이름은 정류장·날짜마다 따로 만들어진다) ④ "설정" → **마이페이지**, 좌측 레일·드로어의 로그아웃 버튼 제거(로그아웃은 마이페이지 안에만) ⑤ 루틴 **수정도 1단계부터** 연다(장소까지 고칠 수 있게) ⑥ 루틴 ②단계에 **최소 시간·최소 환승·최소 도보** 정렬 칩과 카드의 "도보 n분" ⑦ 정류장 표시 아이콘을 **정류장 표지판 모양**으로 교체(색도 함께 바뀌도록 함수형 아이콘으로 — 켜짐일 때 흰색이 안 먹던 것도 고쳐짐). 겸사겸사 회원가입 이메일 칸에 라벨이 안 뜨던 것(TdyInput 은 `label` 값이 있어야 슬롯을 그린다)도 수정
  · `AuthDtos.java` `AuthService.java` / `views/MapView.vue` `RoutineEditView.vue` `SettingsView.vue` `SignupView.vue` `ScheduleMapView.vue` `components/incident/IncidentPopup.vue` `components/common/NavRail.vue` `SideDrawer.vue` `stores/ui.js` `stores/auth.js` `api/user.js` `utils/icons.js` `utils/incidents.js` / `docs/API.md` `docs/DESIGN.md`
- 2026-11-19 · **화면 정리 4건** — ① 검색 패널 입력 전 화면에서 내 루틴·스케줄러·즐겨찾기 바로가기를 빼고 **최근 검색만** 남김(왼쪽 레일에 같은 메뉴가 있음) ② 노선 번호 배지를 **6글자에 맞춘 같은 크기의 직사각형**으로 — `2200-1` 처럼 긴 번호가 줄바꿈되던 것을 막고 번호 길이와 상관없이 폭이 같다(`RouteBadge` `min-width:6ch`, 검색 행 `.srow .bx` 36×36 → 48×36) ③ **루틴 추가를 3단계 화면으로** — 한 화면 스크롤 대신 ① 출발·도착(칸에 바로 검색) ② 탈 노선 ③ 이름·탑승 시각+알림 설정, 진행 표시(1/3)와 하단 고정 버튼 하나. 수정은 ③부터 연다 ④ **지도 오른쪽 버튼을 3개로** — `+` · 내 위치 · 챗봇만 두고 표시 토글 4개(화장실·이례상황·노선·정류장)는 `+` 안으로. **"지도 연하게" 는 뺐다**(`ui.dimMap`·`.tiles-dim`·`mapDim` 아이콘까지 정리)
  · `views/web/WebSearchPanel.vue` `components/common/RouteBadge.vue` `styles/base.css` / `views/RoutineEditView.vue` `components/routine/PlacePickerSheet.vue` / `views/MapView.vue` `components/map/TmapContainer.vue` `stores/ui.js` `utils/icons.js` / `docs/DESIGN.md`
- 2026-11-18 · **원탭은 입력창에 넣고, 종류는 둘로** — ① 원탭 문구를 누르면 바로 전송하지 않고 **입력창에 들어간다**(종류가 정보글로 바뀌고 커서가 입력창으로). 그대로 보내도 되고 덧붙여 써도 된다 ② 직접 쓸 때 고르는 종류를 `일반글 · 정보글` **둘**로(전에는 혼잡도·잔여좌석·버스 통과까지 넷). 쓴 사람에게 종류를 자세히 묻지 않고 유효시간이 걸리는지만 정한다 — 새 종류 `INFO`(10분). 원탭 문구는 서버가 내용을 아니까 `CROWD`·`SEAT`·`PASS` 로 더 정확하게 나뉜다
  · `ChatKind.java` `ChatTemplates.java` / `components/chat/QuickMessages.vue` `ChatInput.vue` `views/MessengerView.vue` / `docs/API.md` `docs/DESIGN.md`
- 2026-11-18 · **직접 쓸 때 종류를 고른다** — 입력창 위 종류 칩(`일반글 · 혼잡도 · 잔여좌석 · 버스 통과`, 서버가 준다)으로 **유효시간**을 정한다. 전에는 직접 쓴 글이 전부 24시간이라 `정류장에 사람 별로 없어요` 가 하루 종일 멀쩡해 보였다. 원탭 문구와 글자가 같은 글은 전처럼 서버가 종류를 고정한다(위장 불가). 종류를 바꿔 자유글 제한을 피할 수 없게, 제한은 **"직접 쓴 글인가"**(`chat_messages.typed`, V8)로 따로 건다
  · `V8__chat_typed.sql` `ChatKind.java` `ChatWriteOptions.java` `ChatTemplates.java` `ChatService.java` `ChatTrustService.java` `ChatSendRequest.java` `ChatMessage.java` `ChatMapper.java/.xml` `ChatController.java` / `api/chat.js` `stores/chat.js` `components/chat/ChatInput.vue` `views/MessengerView.vue` / `docs/API.md` `docs/DB.md` `docs/DESIGN.md`
- 2026-11-18 · **직접 쓴 글도 제보로 집계** — 원탭 문구와 글자가 같은 글만 도움 알림·광고 제거권·주간 요약에 들어가던 것을 고쳤다. `정류장에 사람 별로 없어요` 처럼 손으로 쓴 쪽이 더 좋은 제보일 수 있는데 손해를 보면 아무도 직접 쓰지 않는다. **잡담은 👍 를 못 받으므로 저절로 걸러진다.** 글 종류(`kind`)는 이제 **유효시간만** 정한다
  · `ChatKind.java` `ChatService.java` `ChatMapper.java/.xml` `ChatServiceRuleTest.java` / `docs/API.md` `docs/DB.md`
- 2026-11-17 · **메신저 정류장 표시 정리** — ① 말풍선의 정류장 태그를 **"전체" 탭에서만** 붙인다(정류장을 고르면 모든 글이 그 정류장 것이라 군더더기) ② **100m 밖에서 열어 본 정류장**은 칩 드롭다운으로 방면을 고를 수 없으므로 목록 맨 위 안내 줄에 방면을 붙인다(`구로구청 → 구로고등학교 · 글은 24시간 뒤…`). 이를 위해 `GET /stops/{id}` 에 `withDirection` 추가
  · `StopController.java` `StopService.java` / `api/stop.js` `components/chat/ChatBubble.vue` `views/MessengerView.vue` / `docs/API.md` `docs/DESIGN.md`
- 2026-11-17 · **메신저 참여·신뢰도 (👍 도움됐어요 · 글 종류별 유효시간 · 신뢰도 0~100)** — 규칙 문서 "정류장 메신저 참여·신뢰도 규칙"(2026-11-17) 반영. ① 글마다 **👍 도움됐어요**(계정당 1번, 한 번 더 누르면 취소 — `DELETE /chat/messages/{id}/like`) + 👍 이 10개 단위를 넘으면 작성자에게 푸시("n명에게 도움이 됐어요", 광고 제거까지 10개 이하면 남은 수도) + 매주 월요일 주간 요약 ② **글 종류**(통과 3분·좌석 5분·혼잡도 10분·자유글 24시간)를 **서버가 글 내용으로 판정** — 원탭 문구 목록을 서버로 옮기고(`GET /chat/templates`) "방금 지나갔어요" 칩 추가. 유효시간이 지나면 흐리게 + "지난 정보", 👍 불가. 모든 글에 경과 시간을 크게 표시 ③ **신뢰도**(비공개, 시작 50): 80+ 닉네임 ✓ / 30~49 자유글 하루 3개·글 접어 표시 / 0~29 원탭 제보만. 같은 내용 5분 3회 → −5·30분 제한, 회복은 검증 제보 +1(하루 5)·무패널티 7일 +3 ④ **광고 제거권** 판정(7일 👍 30개 또는 30일 100개, 상호 👍·자유글 제외, 신뢰도 50 이상) — 앱에 광고 영역이 없어 상태만 계산해 메신저에 진행도로 보여 줌. 미구현: 신고 누적 숨김 −10(신고 기능·운영자 검토 화면 없음)
  · `V7__chat_feedback.sql` `ChatKind/ChatBand/ChatTemplate/ChatTrust/ChatMe/ChatLikeResult.java` `ChatTemplates.java` `ChatTrustService.java` `ChatWeeklyJob.java` `ChatService.java` `ChatController.java` `ChatMapper.java/.xml` `ChatMessage.java` `TdyProperties.java` `ErrorCode.java` `SecurityConfig.java` `PushPayload.java` `ChatServiceRuleTest.java` / `api/chat.js` `stores/chat.js` `composables/useStomp.js` `utils/time.js` `utils/icons.js` `components/chat/ChatBubble.vue` `QuickMessages.vue` `views/MessengerView.vue` / `docs/API.md` `docs/DB.md` `docs/DESIGN.md`
- 2026-11-17 · **익명 메신저 점검 수정 3건** — ① 메신저 화면끼리 이동할 때(정류장↔주변, 다른 정류장) 같은 컴포넌트가 재사용돼 `onMounted` 가 다시 돌지 않아 정류장 상세가 이전 것으로 남던 문제 → `hereId` 변화에 맞춰 다시 읽음(100m 안인데 글쓰기가 잠기던 증상 해소) ② 위치 권한 거부·실패를 "주변에 정류장이 없습니다" 로 알리던 것을 사유 그대로 안내 ③ 다른 탭을 고르면 펼쳐 둔 방향 목록 닫기. 겸사겸사 같은 조회가 두 번 나가던 것도 막음
  · `views/MessengerView.vue`
- 2026-11-17 · **같은 이름 정류장 칩을 묶고 방향 목록으로 펼치기** — `구로구청` 칩 하나 → 누르면 `17112 · 구로4동우체국… 방면`, `17111 · 구로고등학교 방면` 이 펼쳐지고 고르면 그 정류장 id 로 이동. 이름이 하나뿐이면 예전 그대로. 100m 제한·전체 탭 읽기 전용·원탭은 그대로
  · `views/MessengerView.vue` / `docs/DESIGN.md`
- 2026-11-17 · **같은 이름 정류장을 방면으로 구분** — 구로구청처럼 이름이 같은 정류장이 여럿일 때 `구로구청 → 구로고등학교` 로 보여 준다(사람은 번호가 아니라 방향으로 가림). 방면은 `route_stops` 의 **다음 정류장** 이름에서 만들고(`GET /stops?withDirection=true`, `route_stops.direction` 컬럼은 23%만 채워져 있어 쓰지 않음), 종점이면 정류장 번호로 폴백. 이름이 하나뿐이면 그대로
  · `StopMapper.xml/.java` `StopDirection.java` `StopService.java` `StopController.java` `ChatMapper.xml` `ChatMessage.java` `ChatService.java` `ChatController.java` / `api/stop.js` `stores/chat.js` `views/MessengerView.vue` `components/chat/ChatBubble.vue` / `docs/API.md` `docs/DESIGN.md`
- 2026-11-16 · **익명 메신저 "전체" 탭 읽기 전용** — 100m 안 정류장들의 글을 모아 보는 기능은 그대로, 전체 탭에서는 입력·원탭 비활성(이전에는 가장 가까운 정류장으로 전송됐음). 글은 정류장 칩을 고른 뒤 그 정류장에만 등록
  · `views/MessengerView.vue` / `docs/DESIGN.md`
- 2026-11-16 · **익명 메신저 버그 7건** — ① 내 글이 좌우를 오가던 것: 브로드캐스트로 추측하던 방식을 버리고 서버가 작성자에게만 보내는 `/user/queue/chat` 사본(`mine:true`)으로 판단 ② 글 목록이 GPS 응답(최대 8초)을 기다리던 것을 분리(정류장 모드는 바로 조회) ③ 위치 확인 중 "주변에 정류장 없음" 단정 → "찾는 중" ④ 같은 내용 60초 차단을 (사용자·정류장) 단위로 ⑤ 새 글은 목록이 바닥 근처일 때만 따라 내려감(내 글은 항상) ⑥ 재연결 시 끊긴 동안 놓친 글 복구(읽던 위치 유지) ⑦ 화면을 떠날 때 목록·주변 정류장 비우기
  · `ChatController.java` `ChatService.java` `ChatServiceRuleTest.java` / `composables/useStomp.js` `stores/chat.js` `views/MessengerView.vue` / `docs/API.md` `docs/DESIGN.md`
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
