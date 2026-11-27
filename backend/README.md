# 탈때야(TDY) v2 백엔드

Java 21 · Spring Boot 3.3 · Maven · MyBatis(XML) · PostgreSQL 16 · Flyway (JPA/Lombok 미사용, NFR-06)

API 계약은 `../docs/API.md`, DB 스키마는 `../docs/DB.md` 를 따른다. **필드명/경로/테이블을 바꿀 때는 문서를 먼저 고치고 프론트와 같이 바꾼다.**
v1·v2 와는 DB 이름(`tdy3`)·스키마가 다르므로 같은 PostgreSQL 에 나란히 둘 수 있다.

## 1. 빠른 시작 (키 없이 MOCK 모드)

```bash
# 1) PostgreSQL 띄우기 (Docker, DB 이름 tdy3)
docker compose up -d

# 2) 서버 실행 — 기동 시 Flyway 가 V1(스키마), V2(공휴일·지하철역) 를 적용하고,
#    MasterDataLoader 가 resources/db/data/*.csv (노선 3,755 · 정류장 54,094 · 정류장순서 228,688) 를 적재한다 (첫 기동 수십 초)
mvn spring-boot:run
```

- 서버: http://localhost:8080 , REST 는 `/api/...`, WebSocket(STOMP) 은 `/ws`
- 상태 확인: `GET /api/health` → `dataSource: "MOCK"`, `push: "LOG_ONLY"`, `transit: "MOCK"`, `catalog.incidents`
- 데모 계정: **`demo / demo1234!`** — 루틴 2개(출근 09:00 — 집(고촌)→회사(충정로) 1004·G6005 경로 2개, 퇴근 18:30), 메신저 글, 더미 이례상황 2건이 미리 들어 있다
- 프론트(Vite) `http://localhost:5173` 에서 CORS 허용됨

```bash
curl -X POST localhost:8080/api/auth/login -H 'Content-Type: application/json' -d '{"loginId":"demo","password":"demo1234!"}'
curl "localhost:8080/api/stops/232000346/arrivals?type=EXPRESS"          # 수행마을.홈플러스 도착정보 (MOCK 차량)
curl "localhost:8080/api/routes/candidates?fromStopId=232000346&toStopId=100000030"
curl "localhost:8080/api/incidents"                                      # 오늘 이례상황 + 영향 노선
curl -H "Authorization: Bearer <토큰>" localhost:8080/api/routines/1/status
```

## 2. VS Code 에서 열기 (Windows, 권장)

1. VS Code 로 저장소 루트 `tdy3` 폴더를 연다 → 권장 확장(Extension Pack for Java, Spring Boot Extension Pack, Vue - Official) 설치
2. 상태표시줄 `Java: Ready` 까지 기다린다 (Maven 은 확장에 내장 — 별도 설치 불필요). JDK 21 은 `JAVA_HOME` 또는 `.vscode/settings.json` 의 `java.configuration.runtimes`
3. `backend/application-local.yml.example` → `backend/application-local.yml` 복사 (아래 §3)
4. 실행 및 디버그(Ctrl+Shift+D) → `백엔드 (Spring Boot :8080)` 또는 `★ 백엔드 + 프론트엔드 같이 실행` → F5. 작업 디렉터리는 `launch.json` 에서 `backend` 로 지정되어 있다
5. 테스트: 왼쪽 테스트 탭 → `tdy-backend` ▶

## 2-1. Eclipse 에서 열기 (Windows)

1. `File > Import > Maven > Existing Maven Projects` → Root Directory 에 `backend` 폴더 → Finish (pom.xml 하나짜리 단일 모듈)
2. JDK 21 이 `Window > Preferences > Java > Installed JREs` 에 있어야 한다
3. `backend/application-local.yml.example` 을 복사해 `backend/application-local.yml` 을 만든다 (아래 §3)
4. `TdyApplication.java` 우클릭 → `Run As > Java Application` (또는 `Spring Boot App`). 작업 디렉터리가 `backend` 여야 `application-local.yml` 을 찾는다
5. Lombok 플러그인 불필요. DTO 는 일반 클래스/record 로 작성되어 있다

## 3. 키·비밀번호 관리 — `application-local.yml` 한 파일

**모든 키와 비밀번호는 `backend/application-local.yml` 하나에서만 관리한다.** `.gitignore` 대상이라 git 에 올라가지 않는다.

```bat
cd backend
copy application-local.yml.example application-local.yml
```

| 키 (`application-local.yml`) | 비워 두면 | 설명 |
| --- | --- | --- |
| `spring.datasource.url / username / password` | `localhost:5432/tdy3`, `tdy` / `tdy1234` | PostgreSQL 접속 |
| `tdy.jwt.secret` | 개발용 기본값 | **배포 전 반드시 32바이트 이상 랜덤 값으로 교체** |
| `tdy.api.gyeonggi-key` / `seoul-key` | MOCK | 경기도 / 서울시 버스 공공데이터 키 (둘 다 비면 MOCK) |
| `tdy.api.seoul-subway-key` | MOCK | 서울 지하철 실시간 도착 |
| `tdy.api.kakao-rest-key` | MOCK 경로 | 카카오 REST API 키 — 대중교통·도보 경로 (`KakaoTransitClient`). 앱의 [카카오맵 → 사용 설정] ON 필요 |
| `tdy.transit.provider` | `kakao` | `tmap` 이면 TMAP 대중교통 API 로 경로 (TMAP 키 필요) |
| `tdy.subway.headway-min` | 5 | 지하철 시작 루틴의 임시 배차 간격 (`HeadwaySubwayTimetable`) |
| `tdy.api.tmap-key` | 주소 "위도,경도" · 장소검색 [] | TMAP 앱키 — POI·역지오코딩과 **프론트 지도(JS SDK)** 가 같이 사용 (`/api/config/public` 으로 내려줌) |
| `tdy.api.kakao-js-key` | 카카오 지도 안 씀 | 카카오 **JavaScript 키**(REST 키와 다른 값) — 프론트 지도를 카카오맵으로 띄울 때. 콘솔의 Web 사이트 도메인에 접속 주소 등록 필요 |
| `tdy.api.map-provider` | 키가 있는 쪽 (둘 다 있으면 `tmap`) | 프론트 지도 고르기: `tmap` \| `kakao` |
| `tdy.api.search-provider` | 카카오 REST 키가 있으면 `kakao`, 없으면 `tmap` | 장소 검색·역지오코딩 고르기: `kakao`(`KakaoPoiClient`·`KakaoGeocodeClient`, REST 키 사용) \| `tmap`. 앱 검색창과 SPATIC 집회 지명 좌표 찾기가 같이 쓴다 |
| `tdy.push.vapid-public / vapid-private` | LOG_ONLY | Web Push 키 (VapidKeyGenerator 로 생성) |
| `tdy.incident.its-key` | ITS 수집 안 함 | 국가교통정보센터 돌발상황 키 (§6) |
| `tdy.cors.allowed-origins` | `http://localhost:5173, http://localhost` | 휴대폰 테스트 시 PC IP 추가 |

`application.yml` 의 `spring.config.import: optional:file:./application-local.yml` 이 이 파일을 불러오고, 그 값이 기본값보다 우선한다.
프론트엔드는 비밀값을 갖지 않는다. 브라우저에 노출돼도 되는 값만 `GET /api/config/public` (`ClientConfigController`: `mapProvider, tmapAppKey, kakaoJsKey, chatRadiusM, chatTtlHours`) 으로 내려 준다. **여기에 비밀값을 추가하지 말 것 (NFR-03).**

## 4. MOCK 모드 vs LIVE 모드

| | MOCK | LIVE |
| --- | --- | --- |
| 조건 | `gyeonggi-key` 와 `seoul-key` 가 **둘 다** 비어 있음 | 둘 중 하나라도 있음 |
| 버스 데이터 | `MockBusClient` 가 요청된 노선마다 가상 차량 3대를 시뮬레이션 (90초마다 한 정류장 전진, 좌석 감소) | 공공데이터 API. 노선 region 에 따라 경기도/서울 클라이언트로 분기 |
| 지하철 | `MockSubwayClient` | `seoul-subway-key` 있으면 실시간 API |
| 경로탐색 | `MockTransitClient` — 프로토타입처럼 3개 경로(최소 환승 / 좌석 여유 / 지하철 환승), 실제 정류장 좌표·노선 사용 | `kakao-rest-key` 있으면 카카오(`KakaoTransitClient` → `KakaoTransitParser` → `LegMatcher` 로 DB 노선·정류장 매칭), 실패 시 MOCK 폴백 |
| 장소검색 / 역지오코딩 | `[]` / 주소 = "위도,경도" | 카카오 로컬 검색(기본) 또는 TMAP POI / 역지오코딩 — `tdy.api.search-provider` |
| 일일 배치 | 노선·역사·공휴일 동기화 no-op | 03:10 노선 보완(일일 상한 `tdy.sync.daily-limit`), 03:30 역사, 04:00 공휴일 |

API 호출 실패 시에는 마지막 정상값을 `stale: true` 로 돌려준다 (NFR-02). 버스 위치·좌석은 60초가 지난 값이면 버리고 빈 목록(`stale: true`)을 돌려준다 — 오래된 위치가 지금 값처럼 보이지 않게. 실시간 위치 폴링은 **최근 5분 안에 조회된 노선**만 30초마다 호출해 API 한도를 아낀다. 도착 시간은 위치로 계산하지 않고 **도착정보 API** 를 쓴다 — 정류장 화면이나 루틴(탑승 30분 전부터)이 요청할 때만 정류장 1건으로 조회하고 30초 기억한다. 호출이 실패하면 다른 값으로 대신 계산하지 않고 "호출 실패 / 도착 정보 없음" 으로 보여 준다.

## 5. 루틴 알람 규칙 A′ (FR-07, API.md §9) — v3: 장소 → 장소, 경로 스냅샷

루틴은 `routines`(장소·시각·설정) + `routine_itineraries`(카카오 경로 스냅샷 + 구간별 고른 노선). 외부 API 는 `POST /routines/candidates` 에서만 부르고 저장 후엔 스냅샷만 쓴다.

`RoutineTargetResolver`
1. 선택 경로마다 첫 대중교통 구간을 본다
   - BUS: 그 구간에서 고른 노선(`RoutineItinerary.usableRoutes`)마다 "희망 탑승 시각 이전에 승차 정류장에 도착하는 마지막 버스"를
     시간표(첫차 + 배차 + 기점→정류장 순번×90초)로 추정, 희망 30분 전부터는 실시간 보정. 가장 늦게 오는 노선 = 그 경로의 대상 버스
   - SUBWAY: `SubwayTimetable.lastTrainBefore(...)` — 지금은 `HeadwaySubwayTimetable`(희망 시각 − `tdy.subway.headway-min`). 실시간 API 가 생기면 구현체만 교체
2. 경로 출발 시각 `departBy = 대상 도착 − (스냅샷 첫 도보 walkToFirstMin + 루틴 walkAdjustMin)`
3. **departBy 가 가장 늦은 경로가 기본 대상** → `alarmAt = departBy − notifyMin`
4. `POST /routines/{id}/target { itineraryId, routeId? }` 으로 바꾸면 오늘만 그 경로/노선 (`routine_daily.target_itinerary_id / target_route_id`)

카카오 경로 → DB 매칭은 `transit.service.LegMatcher` (번호 꼬리표 제거 + 형상 끝점 250m 안의 정류장 + 순번 순서). 매칭 안 된 노선은 형상·시간만 표시.

`RoutineScheduler` (60초): DEPART 푸시(alarmAt 부터 대상 버스가 오기 전까지 — 알림 시각을 놓쳐도 늦게라도 1회), BOARDING_CHECK 푸시(도착 시각), INCIDENT 푸시(선택 경로의 버스 구간에 새 이례상황) — 하루 1회, 사용자 설정(`settings.push` 등)이 꺼져 있으면 보내지 않음. 루틴을 고쳐 알림 시각이 바뀌면 그날 기록을 지워 다시 보낸다. 푸시는 그 계정으로 알림을 켠 브라우저(`push_subscriptions`)가 있어야 전달된다 — 없으면 로그에 `[푸시] … 보내지 못했습니다`, 앱이 열려 있으면 프론트(`useRoutineAlarmWatcher`)가 `Routine.departSentAt` 을 보고 화면에서 울린다. 이례상황으로 알람 시각을 당기지 않는다. 푸시 payload 의 `url` 은 `/notification/{routineId}`.

## 6. 이례상황 수집 (FR-11) — 원천 추가 방법

```
com.tdy.domain.incident
├─ model      Incident(+Geometry POINT/LINE/POLYGON), IncidentImpact(노선별 영향 구간)
├─ source     IncidentSource 인터페이스
│             ├─ SpaticProtestSource   서울경찰청 교통정보센터(spatic.go.kr) "MM월 dd일 행사 및 집회" 글 크롤링 (Jsoup)
│             │                        오늘 글 찾기: 목록(assem.do, JS 라 보통 빈 표) → DB 의 마지막 글 번호(또는 spatic-seed-seq)에서 상세 "다음글" 링크 따라가기
│             │                        집회 표 → POINT/구간 LINE + ※행진 LINE(出 시각), 행사 코스·통제구간 → LINE(통제시간 우선). 좌표는 TMAP POI
│             │                        경유지 2개 이상인 선은 WalkRouteClient(카카오 도보경로)로 도로를 따라 잇고 반경 150m, 실패 시 직선 400m
│             ├─ SpaticDetailParser    상세 HTML → Item(시간·장소·행진) 순수 파서. 픽스처 src/test/resources/spatic/*.html 로 테스트
│             ├─ SpaticTls             spatic.go.kr 인증서 체인(PKIX) 우회/보강 — spatic-ca-pem(정석) 또는 spatic-insecure-tls(기본)
│             └─ ItsEventSource        [자리표시자] ITS 돌발상황 — its-key 가 있어야 동작, 구현 순서는 클래스 주석
├─ service    IncidentImpactService  geometry ↔ route_paths/route_stops 겹침 계산 → incident_routes(from_seq~to_seq)
│             IncidentService        조회 (지도·노선·루틴·경로)
└─ batch      IncidentCollectJob     기동 시 + 매시 5분: 모든 원천 fetch → (source, source_ref) upsert → 영향 재계산
```

새 원천(예: 김포시 공지)을 붙이려면 (TOPIS 실시간 돌발은 `TopisAccCollectJob` 이 5분마다 별도로 수집)
1. `IncidentSource` 를 구현하는 `@Component` 를 `source` 패키지에 만든다. `sourceCode()`(SPATIC|ITS|MANUAL 또는 새 코드), `enabled()`, `fetch(LocalDate)` 를 채우고 **`source`·`sourceRef`(원문 URL/이벤트 ID) 를 반드시 넣는다** — 중복 수집 방지 키
2. 좌표가 있어야 영향 계산이 된다. 장소명만 있으면 `PoiClient`(TMAP) 로 좌표를 찾고, 못 찾으면 건너뛴다
3. 필요하면 `TdyProperties.Incident` 에 on/off 설정을 추가한다 (`application.yml` 의 `tdy.incident.*`)
4. 예외는 안에서 잡고 빈 목록을 돌려준다 — 한 원천의 실패가 다른 원천을 막지 않도록
5. `/api/health` 의 `catalog.incidents` 와 `GET /api/incidents` 로 수집 결과를 확인한다

**ITS 키 넣는 법**: `application-local.yml` 의 `tdy.incident.its-key` 에 키를 넣고 `ItsEventSource` 주석의 TODO 순서대로 API 호출을 구현한다 (키만 넣으면 아직 빈 목록).
SPATIC 크롤링을 끄려면 `tdy.incident.spatic-enabled: false`. 글 번호 탐색 시작점은 `spatic-seed-seq`(DB 에 SPATIC 이례상황이 있으면 그 글 번호부터). 시연용 더미·CSV 원천은 제거됨 (SPATIC·TOPIS 실데이터).

**SPATIC 페이지 구조가 바뀌면** `SpaticDetailParser` 만 고치고, 새 페이지를 `src/test/resources/spatic/` 에 저장해 `SpaticDetailParserTest` 로 확인한다 (hwp JSON 주석 `<!--[data-hwpjson]…-->` 은 지워도 됨).

## 7. VAPID 키 생성 (PWA 푸시)

VS Code: F5 목록에서 `VAPID 푸시 키 만들기` 실행 (Eclipse: `src/main/java/com/tdy/infra/push/VapidKeyGenerator.java` 우클릭 → `Run As > Java Application`) → 콘솔의 두 줄을 `application-local.yml` 의 `tdy.push` 아래에 붙여넣고 재시작 → `/api/health` 의 `push` 가 `ENABLED`.
터미널: `mvn -q compile exec:java -Dexec.mainClass=com.tdy.infra.push.VapidKeyGenerator`. 키가 없으면 payload 가 서버 로그에 `[푸시 LOG_ONLY]` 로 찍히므로 알람 로직은 키 없이도 확인할 수 있다.

## 8. 패키지 구조

```
com.tdy
├─ global          config(TdyProperties/CORS/WebSocket) · security(JWT) · exception(ErrorCode §13) · common(GeoUtil·TimeUtil·health·config)
├─ domain          auth · user · search(검색·역지오코딩·최근검색) · stop · subway(역) · bus(실시간 캐시/도착정보/SSE) · route
│                  prediction · transit · incident · routine(장소→장소 다중 경로 루틴 엔진) · notification(푸시) · favorite · chat · holiday
│                  각 도메인: controller / service / mapper(인터페이스) / dto (incident 는 model)
├─ infra.external  gyeonggi · seoul · tmap(경로·POI·역지오코딩) · holiday · mock  (외부 API 클라이언트, ExternalClientConfig 가 MOCK/LIVE 선택)
├─ infra.ml        DummySeatPredictor (resources/ml/*.json) · OnnxSeatPredictor(자리표시자)
├─ infra.push      WebPushSender · PushPayload · VapidKeyGenerator
└─ batch           MasterDataLoader(1) · DemoDataInitializer(2) · IncidentCollectJob(3) · RouteSyncJob(10) · StationSyncJob · HolidaySyncJob
                   (괄호 = 기동 시 실행 순서)
```

MyBatis SQL 은 `src/main/resources/mapper/*.xml`, 마이그레이션은 `src/main/resources/db/migration/V{n}__*.sql`.
스키마를 바꿀 때는 기존 V 파일을 수정하지 말고 새 V 파일을 추가한다. 데모 계정·루틴·메신저 글은 SQL 이 아니라 `DemoDataInitializer` 가 만든다 (BCrypt 해시를 기동 시 생성).

## 9. 좌석 예측 모델 교체

`SeatPredictor` 인터페이스 뒤에 `DummySeatPredictor` 가 붙어 있다 (`resources/ml/dummy_model.json` 계수).
Python 으로 학습한 모델을 ONNX 로 내보낸 뒤 `OnnxSeatPredictor` 의 주석대로 교체하면 다른 코드는 바꿀 필요가 없다.
입력 피처는 `resources/ml/feature_spec.json`, `/api/predictions/about` 은 `resources/ml/model_meta.json` 을 읽는다.

## 10. 자주 쓰는 명령

```bash
mvn -q -DskipTests compile      # 컴파일만
mvn -DskipTests package         # 실행 jar (target/tdy-backend-0.1.0.jar)
mvn spring-boot:run -Dspring-boot.run.profiles=dev   # DEBUG 로그
docker compose down -v          # DB 초기화 (마스터 CSV 는 다음 기동 때 다시 적재)
```
