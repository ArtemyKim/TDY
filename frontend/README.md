# 탈때야(TDY) v2 프론트엔드

Vue 3 + Vite 5 + Pinia + Vue Router + Axios + PWA(vite-plugin-pwa, injectManifest) 로 만든 모바일 웹 앱입니다.
화면 디자인은 `docs/prototype.html`(20개 화면)을 그대로 옮겼고, 가짜 지도만 TMAP JS SDK 로, 가짜 데이터만 `docs/API.md` 의 실제 API 로 바꿨습니다.
TypeScript 와 UI 프레임워크는 쓰지 않고 `src/styles/tokens.css`(DESIGN.md §1) + `base.css`(프로토타입 공통 클래스) 로 직접 스타일링합니다.

## 1. 설치 · 실행

```bash
cd frontend
npm install
cp .env.example .env     # Windows: copy .env.example .env  (기본값 그대로면 생략 가능)
npm run dev              # http://localhost:5173
npm run build            # dist/ 생성 (dist/sw.js 포함)
npm run preview          # 빌드 결과 미리보기 (PWA 테스트는 preview 또는 https 환경에서)
```

## 2. 설정 — 프론트엔드에는 키가 없습니다

**모든 키·비밀번호는 `backend/application-local.yml` 한 파일에서 관리합니다.**
지도 키도 거기에 넣으면 앱 시작 시 `GET /api/config/public` 으로 받아 옵니다 (`src/composables/useMap.js`).
지도는 TMAP(`tmap-key`) 또는 카카오맵(`kakao-js-key`) 중 서버 설정 `tdy.api.map-provider` 가 고른 쪽이 뜹니다 — 래퍼는 `useTmap.js` / `useKakaoMap.js`, 화면은 `useMap.js` 만 씁니다.
그래서 지도를 보려면 백엔드가 켜져 있어야 합니다. 키가 없으면 지도 자리에 "TMAP 앱키를 설정하면 지도가 표시됩니다" 같은 안내가 뜨고, 시트·카드는 그대로 동작합니다.

| 변수 | 설명 | 기본값 |
| --- | --- | --- |
| `VITE_API_BASE` | 백엔드 API 주소 (끝에 `/api`). 휴대폰 테스트 시 PC IP 로 변경 | `http://localhost:8080/api` |

- STOMP WebSocket 주소는 `VITE_API_BASE` 에서 자동으로 `ws://host/ws` 로 만듭니다 (`src/api/chat.js`).
- 백엔드가 MOCK 모드여도 (`/api/health` 의 `dataSource`) 모든 화면이 동작합니다.

## 3. 폴더 구조

```
src/
  main.js / App.vue / sw.js     진입점(SW 등록·로그인 복원) / 390px 폰 프레임 / 서비스워커(푸시·알림 클릭 → /notification/{routineId})
  styles/     tokens.css(DESIGN.md §1 그대로), base.css(프로토타입 .scr/.btn/.card/.pin/.sheet … 전역 유틸)
  api/        docs/API.md 엔드포인트 1개 = 함수 1개 (http, config, auth, user, search, recent, stop, route, station, transit, incident, prediction, routine, favorite, chat, push)
  stores/     auth, map, search, routine, favorite, chat, toast, ui
  composables/ useTmap(SDK 로더), useSse, useStomp, usePush, useGeolocation, useInstallPrompt, useToast, useRequireLogin, useAlightWatcher(하차 알림 300m)
  components/ common(TopBar, TdyButton, …, SideDrawer, Toast) / map(TmapContainer, MapMarkers) / bus / routine / chat / incident
  views/      화면 1개 = 파일 1개 (DESIGN.md §3)
```

모든 파일 첫 줄에 "무엇을 하는지 · 어떤 FR 을 위한 것인지" 한국어 주석이 있습니다.

## 4. 화면 목록 (프로토타입 → 라우트)

| 프로토타입 | 파일 | 라우트 |
| --- | --- | --- |
| main | `views/MapView.vue` | `/` |
| drawer | `components/common/SideDrawer.vue` | (전역 오버레이) |
| search | `views/SearchView.vue` | `/search` |
| place | `views/PlaceView.vue` | `/place?name&address&lat&lng` · `/place?pin=origin\|dest` |
| routes | `views/TransitRoutesView.vue` | `/transit` |
| routemap | `views/IncidentMapView.vue` | `/transit/incident/:id` |
| stopdetail | `views/StopDetailView.vue` | `/stops/:id` |
| station | `views/StationDetailView.vue` | `/stations/:id` |
| routedetail | `views/RouteDetailView.vue` | `/routes/:id?stopId=` |
| messenger | `views/MessengerView.vue` | `/chat/:stopId` |
| login / signup / reset | `views/LoginView.vue` `SignupView.vue` `ResetView.vue` | `/login?next=` `/signup` `/reset?token=` |
| settings | `views/SettingsView.vue` | `/settings` |
| howpred | `views/HowPredictView.vue` | `/about/prediction` |
| favorites | `views/FavoritesView.vue` | `/favorites` 🔒 |
| routines | `views/RoutinesView.vue` | `/routines` 🔒 |
| routineadd | `views/RoutineEditView.vue` | `/routines/new` `/routines/:id` 🔒 |
| notification | `views/NotificationView.vue` | `/notification/:routineId` 🔒 |

🔒 화면은 비회원이면 토스트 "로그인이 필요해요" 후 `/login?next=` 로 보내고, 로그인하면 원래 화면으로 돌아옵니다.

## 5. 푸시 알림 테스트 (Android)

1. 백엔드를 띄우고 로그인합니다 (푸시 API 는 🔒).
2. **설정 → 알림 → 푸시 알림** 토글을 켜면 권한 요청 → `GET /push/vapid-public-key` → `pushManager.subscribe` → `POST /push/subscriptions` 순서로 구독하고 `PATCH /users/me/settings { push:true }` 를 보냅니다.
3. 서버가 보낸 푸시를 누르면 payload 의 `url`(`/notification/{routineId}`)로 이동합니다.

### Android Chrome
- `npm run dev` 는 `localhost` 에서 서비스워커가 동작합니다. 휴대폰에서 테스트하려면 PC 와 같은 Wi-Fi 에서
  `chrome://inspect` 포트 포워딩(5173, 8080) 을 쓰거나, `npm run build && npm run preview -- --host` 후 **https** 로 접근해야 합니다
  (https 가 아니면 푸시 구독이 안 됩니다. ngrok/cloudflared 같은 터널을 추천).
- Chrome 메뉴 → **홈 화면에 추가** 로 설치하면 앱처럼 실행됩니다.
- 하차 알림은 서버 푸시가 아니라, 앱이 켜져 있을 때 GPS 로 하차 정류장 300m 안에 들어오면 로컬 알림을 띄웁니다 (`useAlightWatcher`).

## 6. 스케줄러 · Google 캘린더 연동 (PC 웹)

스케줄러(`/schedules`)는 월간 달력 + 날짜별 일정 목록입니다. 일정 행이나 달력 칸을 **우클릭**(또는 꾹 누르기)하면 수정·삭제 메뉴가 뜹니다.
일정은 **계정별로 서버(DB `schedules`, `/api/schedules`)에 저장**되며 로그인해야 들어갈 수 있습니다. 예전 버전이 브라우저(localStorage `tdy.schedules`)에 남긴 일정은 처음 스케줄러를 열 때 그 계정으로 옮겨집니다.

달력 머리의 📅 버튼(`/schedules/sync`)에서 Google 캘린더의 앞으로 2주 일정을 가져올 수 있습니다. 브라우저에서 구글 로그인(페이지 이동, 토큰 방식)을 하고
Calendar API 를 직접 부르므로 **서버 설정은 없고 OAuth 클라이언트 ID만 필요**합니다 (`composables/useGcal.js`).

**스케줄러에서 만든 일정을 구글 캘린더에 등록**할 수도 있습니다. 캘린더를 한 번 연결하면 일정 추가·수정 화면에 "Google 캘린더에도 등록" 토글이 생깁니다.
- 저장하면 구글 기본 캘린더에 일정을 만들거나 고칩니다 (시작 = 출발 시각, 끝 = 출발 + 경로 소요 시간, 장소 = 도착지). 일정을 지우면 구글에서도 지웁니다.
- 구글에서 **가져온** 일정(`src: 'google'`)의 원본은 고치거나 지우지 않습니다.
- 권한 범위는 `https://www.googleapis.com/auth/calendar.events`(보기 + 만들기·수정·삭제)입니다. 예전(읽기 전용)에 연결한 사람은 구글 동의 화면에서 한 번 더 허용해야 하고, 콘솔 **OAuth 동의 화면 → 범위**에 이 범위를 추가해 두는 것이 좋습니다.
- 구글 로그인이 끊긴 상태(1시간 경과·새로고침)에서 저장하면 구글 로그인에 다녀온 뒤 등록합니다. 그 상태에서 지운 일정은 다음 구글 로그인 때 구글에서 지워집니다.

**카카오 톡캘린더**도 같은 화면에서 연결합니다 (`composables/useKcal.js`). 구글과 달리 키는 서버에 둡니다.
- 카카오 디벨로퍼스 → 앱 → **플랫폼 키 → REST API 키**: 키 값과 클라이언트 시크릿 코드를 `backend/application-local.yml` 의 `kakao-login-rest-key` / `kakao-login-client-secret` 에 넣고,
  같은 화면의 "카카오 로그인 리다이렉트 URI"에 `http://localhost:5173/schedules/sync` 등록. **카카오 로그인 사용 설정 ON**, 동의항목 **톡캘린더 및 일정 생성, 조회, 편집/삭제(talk_calendar)** 를 "이용 중 동의"로.
- 권한 심사 전에는 **카카오 앱 멤버 계정만** 톡캘린더 API 를 쓸 수 있습니다 (앱 → 멤버에서 초대).
- 등록·수정·삭제는 구글과 같습니다. 단 톡캘린더는 시각을 5분 단위로만 받아 시작은 내림, 끝은 올림합니다.
- **가져오기는 날짜·시각만** 됩니다. 톡캘린더 API 가 다른 곳(카카오톡)에서 만든 일정의 제목·장소·id 를 주지 않습니다. "톡캘린더 일정"이라는 이름으로 들어오니 제목과 도착지를 직접 채웁니다.

아래는 Google 쪽 준비입니다.

1. [Google Cloud 콘솔](https://console.cloud.google.com/) → 프로젝트 만들기 → **API 및 서비스 → 라이브러리 → Google Calendar API 사용 설정**
2. **OAuth 동의 화면** → 외부(테스트) → 테스트 사용자에 본인 Gmail 추가
3. **사용자 인증 정보 → 사용자 인증 정보 만들기 → OAuth 클라이언트 ID → 웹 애플리케이션**
   - 승인된 JavaScript 원본: `http://localhost:5173` (프론트를 여는 주소 그대로. 다른 포트·주소면 그 값)
   - 승인된 리디렉션 URI: `http://localhost:5173/schedules/sync` (구글 로그인 뒤 이 화면으로 돌아옵니다)
4. 만들어진 `…apps.googleusercontent.com` 값을 앱의 캘린더 연동 화면 입력칸에 붙여넣고 저장 → **구글 로그인** → 일정 선택 → 가져오기
   - 클라이언트 ID는 이 브라우저(localStorage `tdy.gcal.clientId`)에만 저장됩니다. 팀원은 각자 넣거나, 같은 ID를 공유해도 됩니다(원본 주소가 같으면 동작).
5. 가져온 일정은 캘린더 시각을 **출발 시각**, 장소를 **도착지**(통합 검색 첫 결과)로 둡니다. 일정을 열어 출발지와 경로를 고르면 지도에 표시됩니다.

- `file://` 로 열면 구글 로그인이 막힙니다. 반드시 `npm run dev`(http://localhost:5173)로 여세요.
- 로그인 토큰은 1시간 유지됩니다. 그 뒤 "다시 불러오기"를 누르면 구글 창이 잠깐 뜹니다.
- 403 "API has not been used" 가 나오면 1번(Calendar API 사용 설정)이 빠진 것입니다.

## 7. Capacitor (안드로이드 앱 패키징)

```bash
npm install
npm run build
npx cap add android        # 최초 1회 (android/ 폴더 생성)
npm run cap:sync           # vite build + 웹 자산을 android/ 로 복사
npm run cap:open           # Android Studio 열기 → 실행
```

- `capacitor.config.json` 의 `appId` 는 `app.tdy.routine`, `webDir` 는 `dist` 입니다. 개발 서버의 API 주소(`VITE_API_BASE`)는 PC IP 로 바꿔 빌드하세요.
- Capacitor 앱(네이티브 WebView) 안에서는 `main.js` 가 서비스워커 등록을 건너뜁니다 (`window.Capacitor.isNativePlatform()`).
- **앱 푸시(FCM)**: 앱 안에서는 웹 푸시가 안 되므로 FCM 으로 받습니다 (`composables/usePush.js`, `@capacitor/push-notifications`). 준비물 두 가지:
  - `android/app/google-services.json` — Firebase 콘솔에서 Android 앱(`app.tdy.routine`)을 등록하고 받은 파일. 없으면 빌드는 되지만 푸시가 동작하지 않습니다.
  - 백엔드 `application-local.yml` 의 `tdy.push.fcm-service-account` — Firebase 서비스 계정 키(JSON) 파일 경로. 파일은 비밀값이라 저장소 밖에 둡니다.
- 앱은 로그인하면(계정의 푸시 설정이 켜져 있을 때) 알림 권한을 묻고 기기 토큰을 서버에 등록합니다. 마이페이지의 푸시 알림 토글로 켜고 끕니다.

## 8. VS Code 에서 열기

1. VS Code → **파일 → 폴더 열기** → `frontend` 폴더 선택.
2. 추천 확장: **Vue - Official (Vue.volar)**, **ESLint**, **Prettier**.
3. 터미널(`Ctrl+\``) 에서 `npm install` → `npm run dev`.
4. 지도는 `backend/application-local.yml` 의 `tdy.api.tmap-key` 를 채우고 백엔드를 켜면 나타납니다.

## 9. 자주 겪는 문제

- **지도 자리에 "TMAP 앱키를 설정하면 지도가 표시됩니다"** → 백엔드가 켜져 있는지, `backend/application-local.yml` 의 `tmap-key` 가 채워졌는지 확인 후 백엔드 재시작.
- **401 로 로그인 화면으로 튕김** → 토큰 만료. `localStorage` 의 `tdy.token` 이 지워지고 `/login?next=` 로 이동합니다.
- **실시간 버스가 30초 폴링으로 표시됨** → SSE(`/stream/routes/{id}`) 연결 실패 시 자동으로 폴링으로 바뀝니다 (NFR-02).
- **메신저 입력이 비활성** → 비회원이거나 정류장에서 100m(`/config/public` 의 `chatRadiusM`) 밖에 있는 경우입니다. 서버가 `CHAT_TOO_FAR` 를 돌려주면 토스트로 알립니다.
