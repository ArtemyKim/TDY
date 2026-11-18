# 탈때야(TDY) v3 API 계약서

v3 변경: 경로 탐색은 **카카오맵 REST API**(대중교통 + 도보), 루틴은 **장소 → 장소 + 선택한 경로 스냅샷**. 지도는 TMAP 또는 카카오맵(`tdy.api.map-provider`), 장소 검색·역지오코딩은 카카오 또는 TMAP(`tdy.api.search-provider`, 기본은 카카오 REST 키가 있으면 카카오).

프로토타입(`docs/prototype.html`, 20개 화면) 기준으로 다시 설계한 계약. 백엔드(Spring Boot)와 프론트엔드(Vue)가 **반드시 같이 따른다.**
바꿀 때는 이 문서 → 양쪽 코드 순서.

- Base URL `http://localhost:8080/api` · 인증 `Authorization: Bearer <JWT>` · 🔒 = ROLE_USER 필요
- 시각: ISO-8601(+09:00) 문자열, 시각만은 `HH:mm`. 좌표는 WGS84 `lat`/`lng`.
- 실패: `{ "code":"ROUTE_NOT_FOUND", "message":"..." }`. 실시간 응답에는 `updatedAt`, `stale`(API 오류로 마지막 정상값 표시 중) 포함 (NFR-02).
- 키가 없으면 MOCK 모드 (`/health`의 `dataSource`). 경로 탐색은 `tdy.api.kakao-rest-key` 가 없으면 MOCK 경로. 마스터 데이터(노선 3,755·정류장 54,094·정류장 순서)는 CSV로 적재되어 항상 DB에 있다.

## 0. 상태·설정
| Method | Path | 응답 |
| --- | --- | --- |
| GET | `/health` | `{ status, dataSource:"MOCK"\|"LIVE", push:"ENABLED"\|"LOG_ONLY", transit:"TMAP"\|"MOCK", modelVersion, catalog:{routes,stops,routeStops,incidents}, serverTime }` |
| GET | `/config/public` | `{ mapProvider:"tmap"\|"kakao", tmapAppKey, kakaoJsKey, kakaoLoginClientId, chatRadiusM:100, chatTtlHours:24 }` 브라우저 공개값만. `mapProvider` = 프론트가 띄울 지도 — `tdy.api.map-provider` 에 적은 쪽의 키가 있으면 그쪽, 아니면 키가 있는 쪽(둘 다 있으면 tmap). `kakaoLoginClientId` = 톡캘린더 연동용 카카오 로그인 REST 키, 비면 연동 꺼짐 |

## 1. 계정 (로그인·회원가입·비밀번호 찾기·설정 화면)
| Method | Path | Body | 응답 |
| --- | --- | --- | --- |
| GET | `/auth/check-id?loginId=` | | `{ available: true }` 회원가입 "중복 확인" |
| POST | `/auth/signup` | `{ loginId, password, email, nickname, agreeLocation }` | `201 { accessToken, user }` 가입 즉시 로그인 |
| POST | `/auth/login` | `{ loginId, password }` | `{ accessToken, user }` 실패 `INVALID_CREDENTIALS` |
| GET 🔒 | `/auth/me` | | `User` |
| POST | `/auth/password-reset/request` | `{ loginId, email }` | `204` 메일 서버 없으면 서버 로그에 토큰 출력. 토큰 30분·1회용 |
| POST | `/auth/password-reset/confirm` | `{ token, newPassword }` | `204` |
| PATCH 🔒 | `/users/me/nickname` | `{ nickname }` 2~10자 | `User` |
| PATCH 🔒 | `/users/me/password` | `{ currentPassword, newPassword }` | `204` 실패 `INVALID_CREDENTIALS` |
| PATCH 🔒 | `/users/me/settings` | `NotificationSettings` 부분 | `User` |
| DELETE 🔒 | `/users/me` | | `204` 모든 데이터 삭제 (NFR-07) |

```json
User = { "id":1, "loginId":"kim", "nickname":"김탈때", "email":"k@x.com", "role":"ROLE_USER",
         "settings": { "push":true, "departAlarm":true, "boardingCheck":true, "alightAlarm":true } }
비밀번호 규칙(프론트·백 동일): 복잡도 제약 없음 — 공백 없이 1~72자. 약관 동의 없음(agreeLocation 만 선택). 아이디 영문·숫자 4~16자.
```

## 2. 검색 (검색 화면·장소 선택)
| Method | Path | Query | 응답 |
| --- | --- | --- | --- |
| GET | `/search` | `q`, `lat`,`lng`(거리순) | `{ routes:Route[], stops:Stop[], stations:Station[], places:Place[] }` 각 최대 20 |
| GET | `/geocode/reverse` | `lat`,`lng` | `{ address, nearestStop: Stop\|null }` "지도에서 직접 찍기" 안내문. 카카오 REST 키·TMAP 키가 둘 다 없으면 address = "위도,경도" |
| GET 🔒 | `/recent-searches` | | `RecentSearch[]` 최근 10건 (비회원은 localStorage) |
| POST 🔒 | `/recent-searches` | `{ targetType:"ROUTE"\|"STOP"\|"STATION"\|"PLACE", targetId?, name, sub?, lat?, lng? }` | `201` |
| DELETE 🔒 | `/recent-searches/{id}` · `/recent-searches` (전체) | | `204` |

```json
Route   = { "routeId","number","region":"GG"|"SEOUL","type":"광역직행"|"일반"|"간선"|"지선"|"마을"|…, "typeGroup":"EXPRESS"|"LOCAL", "origin","destination","isExpress","headwayMin","firstBus","lastBus" }
Stop    = { "stopId","name","stopNumber","region","lat","lng","direction"?, "distanceM"? , "routeNumbers":["1004","G6005"] }   // routeNumbers 최대 6개 미리보기
Station = { "stationId","name","line","lineColor","lat","lng" }
Place   = { "name","address","lat","lng" }
RecentSearch = { "id", "targetType", "targetId", "name", "sub", "lat", "lng", "searchedAt" }
typeGroup: 광역직행·광역좌석·광역급행·광역·공항·시외 → EXPRESS(좌석 제공), 그 외 → LOCAL(혼잡도만)
```

## 3. 정류장 (지도 메인 바텀시트·정류장 상세)
| Method | Path | Query | 응답 |
| --- | --- | --- | --- |
| GET | `/stops` | `lat`,`lng`,`radius`(기본 500, 최대 3000) | `Stop[]` 거리순, 최대 400개. 프론트는 화면 범위(줌)에 맞춰 radius 를 보내고, 줌 13 미만에서는 조회하지 않음 |
| GET | `/stops/{stopId}` | | `Stop + { routes: Route[], subway: Station\|null }` 같은 이름 지하철역이 150m 안에 있으면 subway |
| GET | `/stops/{stopId}/arrivals` | `type`=`ALL\|EXPRESS\|LOCAL` | `{ stopId, arrivals: Arrival[], updatedAt, stale }` **노선당 1건**(가장 빨리 오는 차). 접근 중인 차가 없는 노선도 `status:"NO_BUS"` 로 포함(맨 뒤). 도착 빠른 순 |

```json
Arrival = { "routeId","number","type","typeGroup","destination",
            "vehicleId", "stopsBefore":2, "whereStopName":"장릉입구", "arrivalSec":180, "arrivalAt",
            "nextArrivalSec": 840 | null,                       // 다음 차 (배차 추정 또는 실시간 2번째 차)
            "remainSeat": 9 | null, "predictedSeat": 2 | null, "congestion":"여유"|"보통"|"혼잡"|null,
            "capacity": 45, "warn": true,                       // warn: predictedSeat ≤ 3 → "만석 임박"
            "alternatives": [ { "number":"G6005","arrivalSec":420,"predictedSeat":18 } ],   // warn 일 때 같은 목적지 대안 ≤2
            "status": "ARRIVING" | "DEPOT" | "NO_BUS" }   // DEPOT: 이 정류장이 노선의 1~2번째(기점)라 앞차가 없음 = 차고지 출발 대기 / NO_BUS: 접근 중인 차 없음. 둘 다 arrivalSec·stopsBefore·vehicleId·좌석 = null
표시 규칙: "3분 후 도착 (2정거장 전 · 장릉입구)". arrivalSec<60 → "곧 도착". typeGroup LOCAL 은 좌석 대신 congestion.
```

### 3-1. 정류장 근처 화장실 (지도 메인 "WC" 토글)
| Method | Path | Query | 응답 |
| --- | --- | --- | --- |
| GET | `/toilets` | `lat`,`lng`,`radius`(기본 500, 50~3000) | `Toilet[]` 거리순, 최대 400개. 정류장 300m 안의 화장실만 들어 있다(적재 시 걸러 둠). 프론트는 정류장을 불러올 때 같은 중심·반경으로 부르고, 토글이 꺼져 있으면 부르지 않음 |

```json
Toilet = { "id", "name", "kind":"공공개방"|"민간개방"|"공중화장실"|"개방화장실"|"간이화장실"|"",   // 원본 표기 그대로
           "region":"SEOUL"|"GG", "address", "openHours":"상시(24시간)" | "정시(09:00~18:00,평일) (휴무: 토요일, 일요일)" | "",
           "lat", "lng", "distanceM" }
```
지도에는 좌표가 같은 화장실(같은 건물 여러 층 등)을 마커 하나로 묶고 개수를 붙인다. 누르면 아래에서 카드(`ToiletPopup`)가 올라와 묶인 화장실의 이름·종류·개방시간·주소와 출처를 보여 준다.

## 4. 노선 (노선·정류장 목록 화면)
| Method | Path | 응답 |
| --- | --- | --- |
| GET | `/routes?number=` | `Route[]` 정확 일치 우선 |
| GET | `/routes/{routeId}` | `Route + { stops: RouteStop[], runningBuses: int }` |
| GET | `/routes/{routeId}/buses` | `{ routeId, buses: Bus[], updatedAt, stale }` |
| GET | `/routes/{routeId}/path?fromStopId&toStopId` | `{ points:[{lat,lng}], fromStop?, toStop? }` 형상(route_paths, 서울만)이 없으면 정류장 직선. from/to 를 주면 그 구간만 잘라 주고 양 끝 정류장 정보 포함 |
| GET | `/routes/{routeId}/incidents` | `IncidentImpact[]` 오늘 이 노선에 걸린 이례상황 |
| GET | `/routes/candidates?fromStopId&toStopId` | `Route[]` 두 정류장을 모두 지나는 노선 (정류장 상세용) |
| GET | `/routes/candidates/legs?fromStopId&toStopId` | `LegRoute[]` 승차→하차 정류장을 **순서대로** 지나는 노선, 순번 포함 — 루틴 등록의 "+ 노선 추가" (경로 구간에 사용자가 노선을 더 넣을 때) |
| GET | `/stream/routes/{routeId}` | SSE event `buses` = `/buses` 응답. 30초 |

```json
RouteStop = { "stopId","seq","name","stopNumber","lat","lng","direction":"상행"|"하행"|"회차"|null, "distM" }
Bus = { "vehicleId","plateNo","lat","lng","stopSeq","stopId","remainSeat","congestion","lowFloor","capacity" }   // capacity: 총 좌석 (경기 API 차종 plateType → 1 소형 15 / 2 중형 29 / 3 대형 45 / 4 2층 70, 모르면 45). 화면은 "현재 33/45석"   // plateNo: API 가 0/빈값이면 "차량 {vehId}" 로 대체
```

## 5. 좌석 예측 (FR-05)
| GET | `/predictions?routeId&vehicleId&targetStopId` | `{ vehicleId, currentSeat, predictedSeat, confidence, modelVersion, predictedAt }` |
| GET | `/predictions/hourly?routeId&stopId` | `{ hours:[{hour, avgSeat, level}] }` |
| GET | `/predictions/about` | `{ modelVersion, trainedAt, factors:[...], accuracy:{mae} }` "예측은 어떻게 계산되나요" 화면 |

## 6. 지하철 (지하철역 상세)
| GET | `/stations?q` · `/stations?lat&lng&radius` | `Station[]` |
| GET | `/stations/{stationId}` | `Station + { nearbyStops: Stop[] }` |
| GET | `/stations/{stationId}/arrivals` | `{ arrivals:[{ line, direction, destination, arrivalSec, congestion? }], updatedAt, stale }` |

## 7. 대중교통 경로 (경로 안내·경로 지도·루틴 후보)
| POST | `/transit/routes` | `{ start:{lat,lng,name}, end:{lat,lng,name}, departAt? }` → `{ itineraries: Itinerary[], incidents: IncidentImpact[], source:"KAKAO"|"TMAP"|"MOCK" }` |

```json
Itinerary = { "id","totalMin","distanceM","arriveAt","transfers","fare","fareMax"?, "firstMode":"BUS"|"SUBWAY",
  "tag":"최소 환승"|"좌석 여유"|"지하철 환승"|null, "legs": Leg[] }
Leg = { "mode":"WALK"|"BUS"|"SUBWAY", "min", "distanceM", "from":LegPoint, "to":LegPoint, "stops"?, "points":[{lat,lng}],
  "routes": LegRoute[],            // BUS: 같은 구간을 가는 노선 묶음 (카카오가 묶어 줌). WALK/SUBWAY 는 []
  "representativeIdx": 0,          // 대표 = 승차 정류장에 가장 빨리 오는 매칭 노선 (실시간 없으면 첫 매칭 노선)
  "line"?, "lineColor"?,           // SUBWAY
  "routeId","number","color","predictedSeat" }   // 대표 노선에서 파생(읽기 전용) — 화면·지도는 이 값을 그대로 쓴다
LegPoint = { "name", "stopId"|null, "lat", "lng" }          // stopId = 우리 DB 정류장/역에 매칭됐을 때만
LegRoute = { "routeId"|null, "number":"8641(평일)", "type":"지선", "typeGroup", "color",
  "fromStopId","toStopId","fromSeq","toSeq",        // 매칭됐을 때만 (실시간·좌석·이례상황 계산용)
  "arrival": Arrival|null, "predictedSeat"|null }   // 승차 정류장 기준 실시간 (TransitService)
규칙
  - 목록 순서: firstMode=BUS 경로 먼저, SUBWAY 시작 경로는 뒤 (화면은 구분선 "첫 구간이 지하철 · 실시간 없음")
  - 출발지→첫 정류장, 마지막 정류장→도착지 도보는 카카오 도보 API 로 서버가 붙인다 (같은 좌표 쌍은 한 번만, 실패 시 직선 + 70m/분)
  - 노선 매칭(LegMatcher): 번호(괄호 꼬리표 제거) 정확 일치 + 형상 첫/끝 점 250m 안의 정류장 + 승차 순번 < 하차 순번. 못 찾으면 routeId=null (형상·시간만 표시)
  - 프론트에서 노선 칩을 누르면 representativeIdx 만 바꿔 도착·좌석 기준을 바꾼다 (재호출 없음)
incidents: 경로의 BUS 구간 매칭 노선에 걸린 이례상황 (있으면 "내 경로에 통제 있음" 배너)
```

## 8. 이례상황 (FR-11, 지도 표시·경로 지도·루틴 경고)
| Method | Path | 응답 |
| --- | --- | --- |
| GET | `/incidents?date=YYYY-MM-DD&lat&lng&radius&active` | `Incident[]` (좌표 주면 반경 내만. `active=true` 면 이미 끝난 것(endsAt < 지금) 제외 — 지도 메인이 사용, 1분마다 재조회) |
| GET | `/incidents/{id}` | `Incident + { impacts: IncidentImpact[] }` |

```json
Incident = { "id", "kind":"PROTEST"|"ACCIDENT"|"CONSTRUCTION"|"EVENT"|"CONTROL", "kindLabel":"집회",
  "title","placeText","startsAt","endsAt","source":"SPATIC"|"TOPIS"|"ITS"|"MANUAL","sourceLabel":"서울경찰청 교통정보센터 집회",
  "confidence":"HIGH"|"MEDIUM"|"LOW",
  "geometry": { "type":"POINT"|"LINE"|"POLYGON", "points":[{lat,lng}], "radiusM": 1000 },
  "buffer": [{lat,lng}] | null,      // 영향 범위 폴리곤: LINE(행진)은 반경만큼 둥글게 띄운 버퍼(GeoUtil.bufferLine), POLYGON 은 그대로, POINT 는 null(원으로 그림)
  "detourText": "서대문에서 하차 권장 · 5호선 환승" | null,
  "affectedRouteIds":[...] }
IncidentImpact = { "incidentId","kindLabel","title","startsAt","endsAt","routeId","number",
                   "fromStop":{stopId,name,seq}, "toStop":{stopId,name,seq}, "detourText" }
지도 표시: 테두리 없는 반투명 붉은 면 (POINT 원 / buffer 폴리곤). 반경은 연구 전까지 임시 1km (`tdy.incident.default-radius-m`).
원천: SPATIC(서울경찰청 교통정보센터 "행사 및 집회" 글 크롤러 `SpaticProtestSource`, 기동 시·매시 5분·07:45 — 집회 POINT/구간 LINE, 행진·행사 코스는 카카오 도보경로로 도로를 따라 그린 LINE, kind PROTEST/EVENT/CONTROL) · TOPIS(서울시 실시간 돌발정보, 5분마다, 키 필요 — `TopisAccCollectJob`) · ITS(키 필요). 시연용 DUMMY·CSV 는 제거됨. SPATIC 과 TOPIS 에 같은 집회가 둘 다 올 수 있음(중복 정리는 추후)
정책: 지연 분·범위를 (행진 여부 × 통제 수준) 규칙표로 정하는 것은 설계 중. 그때까지 "이례상황 있음" 수준으로만 안내하고 알람은 당기지 않는다.
```

## 9. 루틴 🔒 (내 루틴·루틴 등록·위젯·알림) — v3: 장소 → 장소 + 경로 스냅샷
| Method | Path | Body | 응답 |
| --- | --- | --- | --- |
| GET | `/routines` | | `Routine[]` |
| POST | `/routines/candidates` | `{ from:Place, to:Place }` | `TransitResponse` (§7, 버스 시작 먼저) — 등록 화면 2단계. **카카오 호출은 여기서만** |
| POST | `/routines/preview` | `RoutineInput` | `RoutinePreview` 등록 화면 "예상 알림" (저장 안 함, 시간표 기준) |
| POST | `/routines` | `RoutineInput` | `201 Routine` |
| PUT | `/routines/{id}` | `RoutineInput` | `Routine` (장소를 바꾸면 프론트가 candidates 를 다시 받아 재선택) |
| PATCH | `/routines/{id}/enabled` | `{ enabled }` | `Routine` |
| PATCH | `/routines/{id}/show-on-map` | `{ showOnMap }` | `Routine` 지도 메인에 이 루틴 경로를 항상 표시 (루틴별 on/off, 전체 on/off 는 프론트가 루틴마다 호출) |
| DELETE | `/routines/{id}` | | `204` |
| GET | `/routines/{id}/status` | | `RoutineStatus` |
| POST | `/routines/{id}/target` | `{ itineraryId, routeId? }` | `RoutineStatus` 오늘만 대상 경로(및 첫 버스 구간 노선) 변경 |
| POST | `/routines/{id}/departed` | | `RoutineStatus` "출발했어요" |
| POST | `/routines/{id}/boarding` | `{ result:"BOARDED"\|"MISSED"\|"SKIPPED", lat?, lng? }` | `{ result, alternative: Itinerary\|null }` MISSED + failoverTransit 면 현재 위치→도착 장소 대안 |

```json
Place = { "name":"집 (고촌)", "lat", "lng" }
RoutineInput = { "name":"출근", "from":Place, "to":Place,
  "itineraries":[ { "itinerary": Itinerary,                       // candidates 가 준 경로를 그대로 (스냅샷)
                    "selectedRouteIds": { "1":["232000073"] } } ],  // 구간 index → 고른 노선 ID (비면 매칭된 노선 전부)
  "boardTime":"09:00", "walkAdjustMin":0, "notifyMin":10, "days":["MON","TUE","WED","THU","FRI"],
  "widgetStartTime":"08:30", "departAlarm":true, "boardingCheck":true, "failoverTransit":true, "alightAlarm":true, "showOnMap":true, "enabled":true }
  itineraries[].itinerary 는 candidates 응답을 그대로 쓰되, 버스 구간 routes[] 에 /routes/candidates/legs 로 받은 LegRoute 를 더 넣을 수 있다 (사용자 수정)
Routine = RoutineInput − itineraries + { "id", "from":Place, "to":Place, "alarmTime":"08:40", "incidents": IncidentImpact[] (오늘 탑승 구간에 걸린 이례상황 — 목록 카드·드로어 표시),
  "itineraries":[ RoutineItinerary ] }
RoutineItinerary = { "id", "priority", "firstMode", "summary":"1004 · 환승 0회", "totalMin","transfers","fare",
  "walkToFirstMin","walkFromLastMin", "firstStopId","lastStopId","lastLat","lastLng", "itinerary":Itinerary, "selectedRouteIds":{...} }
RoutinePreview = { "targetIndex", "targetRouteId", "busArrivalAt", "departBy", "alarmAt",
  "perItinerary":[ { "index","firstMode","summary","routeId","number","busArrivalAt","departBy" } ] }
RoutineStatus = { "routine":Routine, "today":"2026-11-03",
  "phase":"IDLE"|"WIDGET"|"ALARM_SENT"|"DEPARTED"|"ARRIVING"|"BOARDING_CHECK"|"DONE",
  "targetItineraryId", "targetRouteId", "targetOverridden":false,
  "candidates":[ { "itineraryId","firstMode","summary", "busArrivalAt","departBy", "isTarget","recommended","reason",
                   "routes":[ { "routeId","number","typeGroup","arrival":Arrival|null,"busArrivalAt","isTarget","recommended","reason" } ] } ],
  "alarmAt","departBy","busArrivalAt", "incidents": IncidentImpact[], "updatedAt","stale" }
알람 규칙 A′(확정): 선택 경로마다 —
  첫 구간 BUS  : 그 구간에서 고른 노선들 각각 "희망 탑승 시각 이전 마지막 버스"(시간표 추정, 30분 전부터 실시간 보정) 중 가장 늦게 오는 것 = 그 경로의 대상 버스
  첫 구간 SUBWAY: SubwayTimetable (임시 HeadwaySubwayTimetable: 희망 시각 − tdy.subway.headway-min). 실시간·좌석 없음. 구현체 교체 가능
  경로 출발 시각 departBy = 대상 도착 − (walkToFirstMin + walkAdjustMin)
  루틴 대상 = departBy 가 가장 늦은 경로. alarmAt = departBy − notifyMin. 사용자가 /target 으로 바꾸면 오늘만 그 경로(및 노선).
  recommended: 대상 노선 예측좌석 ≤3 이고 더 여유 있는 노선(어느 경로든)이 있을 때.
  출발 확인·탑승 확인(routine_daily)은 루틴당 하루 1건 — 대상 경로가 바뀌어도 그대로 이어진다.
하차 알림(alightAlarm): 서버 푸시 없음. 앱이 켜져 있을 때 프론트가 GPS 로 대상 경로의 마지막 하차 지점(lastLat/lastLng) 300m 이내 진입 시 로컬 알림. 환승 하차 알림은 없음.
```

## 9-1. 스케줄러 일정 🔒 (스케줄러·일정 수정·일정 지도·캘린더 연동) — 계정별 저장
| Method | Path | Body | 응답 |
| --- | --- | --- | --- |
| GET | `/schedules` | — | `Schedule[]` (날짜·시각 순) |
| POST | `/schedules` | `Schedule` (id·createdAt 제외) | `201 Schedule` |
| PUT | `/schedules/{id}` | `Schedule` (id·createdAt 제외) | `Schedule` · 남의 일정이면 `SCHEDULE_NOT_FOUND` |
| DELETE | `/schedules/{id}` | — | `204` (되돌리기는 프론트가 같은 내용으로 다시 POST → 새 id) |

```json
Schedule = { "id", "title"(필수, ≤60), "color", "on"(알림 받기), "date":"YYYY-MM-DD", "time":"HH:mm"(출발 시각),
             "from":{name,lat,lng,...}|null, "to":{...}|null, "itinerary": Itinerary|null(고른 경로 스냅샷), "source":"KAKAO"|"TMAP"|"MOCK"|null,
             "pre": 분|null(미리 알림), "lead": 분(0~120, 기본 5), "src":"직접"|"google"|"kakao"(어디서 온 일정인지),
             "gcalId"?(구글 캘린더 일정 id), "kcalId"?(톡캘린더 일정 id), "gcalLoc"?(가져온 캘린더의 장소 원문), "createdAt" }
```
from/to/itinerary 는 서버가 해석하지 않고 보낸 JSON 그대로 저장·반환한다. 알림 발송은 아직 없다(설정값만 저장).
gcalId/kcalId: 그 캘린더에서 **가져온** 일정(src 가 그 캘린더)이면 원본 id(중복 가져오기 방지), 아니면 우리가 그 캘린더에 **등록한** 일정의 id(수정·삭제에 사용).
캘린더 읽기·쓰기 자체는 프론트가 구글·카카오 API 를 직접 부른다 (`composables/useGcal.js`, `useKcal.js`).

## 9-2. 톡캘린더 연동용 카카오 토큰 🔒
| Method | Path | Body | 응답 |
| --- | --- | --- | --- |
| POST | `/kakao/token` | `{ code, redirectUri }` (카카오 로그인에서 받은 인가 코드, 로그인 때 쓴 리다이렉트 URI) | `{ accessToken, expiresIn(초) }` |

서버가 `kauth.kakao.com/oauth/token` 으로 인가 코드를 토큰으로 바꿔 준다(클라이언트 시크릿이 서버에만 있어서). 토큰은 서버에 저장하지 않는다.
실패는 `400 KAKAO_LOGIN_FAILED`(메시지에 카카오 오류 코드, 예: KOE320 인가 코드 만료) — 401 은 탈때야 로그인 만료에만 쓴다.

## 10. 푸시 🔒
| GET | `/push/vapid-public-key` · POST/DELETE `/push/subscriptions` · POST `/push/test` | 기존과 동일 |
payload: `{ type:"DEPART"|"BOARDING_CHECK"|"INCIDENT"|"TEST", title, body, routineId, url:"/notification/{routineId}" }`

## 11. 즐겨찾기 🔒 (즐겨찾기 화면: 정류장·노선·장소 3그룹, 편집 모드, 실행취소)
| GET | `/favorites` | `{ stops: FavStop[], routes: FavRoute[], places: FavPlace[] }` |
| POST | `/favorites` | `{ targetType:"STOP"\|"ROUTE"\|"PLACE", targetId?, name?, address?, lat?, lng? }` → `201 Favorite` |
| DELETE | `/favorites/{id}` | `204` (실행취소는 프론트가 같은 body 로 다시 POST) |
| PUT | `/favorites/order` | `{ ids:[...] }` |

```json
FavStop  = { "id","stop":Stop, "arrivals": Arrival[] }   // 즐겨찾기 화면에 바로 도착정보 (최대 3)
FavRoute = { "id","route":Route }
FavPlace = { "id","name","address","lat","lng" }
```

## 12. 익명 메신저 (정류장별)
- 읽기: `GET /chat/messages?stopId=` / `?stopIds=a,b`(주변 정류장 묶음 = 화면의 "전체" 탭, 최대 50개) / `?all=true` → `ChatMessage[]` 최근 24시간, 최대 100. 셋 중 하나는 있어야 함(없으면 `VALIDATION_ERROR`)
- `GET /chat/stops/active` → `[{ stopId, name, count }]` 24시간 내 글 있는 정류장 (새 글 수 배지)
- 화면의 필터 칩은 **내 위치 100m 안의 정류장** — 기존 `GET /stops?lat&lng&radius=100` 을 그대로 쓰고, 글 수는 `stops/active` 와 맞춘다
- WebSocket STOMP `/ws`: 구독 `/topic/chat/stop/{stopId}`, `/topic/chat/all`; 전송 🔒 `/app/chat` `{ stopId, content, lat, lng }`
- 규칙: 사용자 위치와 정류장 거리 ≤ **100m** 아니면 `CHAT_TOO_FAR`(전송 시점에 서버가 다시 계산, 좌표가 없으면 거부). 닉네임은 **(사용자, 정류장, 날짜)마다 랜덤 생성**(예: "파란우산")되어 같은 날 같은 정류장에서는 유지. 24시간 지난 글은 숨김(배치 삭제).
- 입력 제한: 최대 **200자**(`tdy.chat.max-length`, 넘으면 `VALIDATION_ERROR`), 제어문자 제거 + `<` `>` 전각 변환. 도배 방지 — 연속 전송 최소 3초·분당 10건·같은 내용 60초(`tdy.chat.min-interval-seconds` / `max-per-minute` / `same-content-seconds`), 걸리면 `CHAT_TOO_FAST`

```json
ChatMessage = { "id","stopId","stopName","nickname","avatarColor","content","createdAt","mine":false }
```

## 12-1. 챗봇 (TDY 교통 도우미, 지도 우측 하단 아이콘)
| Method | Path | 응답 |
| --- | --- | --- |
| GET | `/assistant/faq` | `{ features: Feature[] }` 기능 안내. 서버 파일 `resources/assistant/faq.json` 그대로, 외부 API 호출 없음 |
| GET | `/assistant/arrival?routeId&stopId` | `AssistantArrival` 노선 하나·정류장 하나의 가장 빠른 차 1건. **이 노선만** 실시간 활성 등록(`/stops/{id}/arrivals` 는 정류장의 모든 노선). 정류장을 지나지 않는 노선이면 `VALIDATION_ERROR` |
| GET | `/assistant/understand?text` | `AssistantIntent` 문장에서 기능·이름 (4단계 AI, 서버와 같은 PC의 Ollama, 질문당 1회, 비로그인 가능). Ollama 가 꺼져 있거나 실패하면 **204**(본문 없음) |

```json
Feature = { "id":"scheduler", "title":"스케줄러", "description":"...", "status":"일정에 맞춘 출발 알림은 준비 중이에요." }
// id: routine | seat-prediction | incident | scheduler | messenger. status = "현재 상태" 문구, 없으면 null
// howTo = 이용 방법 단계 문자열 배열 (있는 기능만, 현재 messenger)
AssistantArrival = { "stopId", "stopName", "arrival": Arrival, "updatedAt", "stale" }
// arrival 은 §3 Arrival 그대로 (nextArrivalSec = 다음 차). status NO_BUS/DEPOT 이면 도착 시간·좌석 null. alternatives 는 항상 빈 배열
// 챗봇 검색은 DB 전용 GET /stops?q= · /routes?number= 를 쓰고, 고른 뒤 /stops/{id}(노선 목록) · /routes/{id}(정류장 목록) 을 쓴다
// 챗봇 이례상황은 기존 §8 GET /incidents?active=true · /routes/{id}/incidents 를 쓴다 (DB, 외부 호출 없음. 장소 거르기는 프론트에서)
// 챗봇 경로 찾기: 출발·도착을 한 번에 입력. 장소는 쪽마다 GET /stations?q= · /stops?q= (DB) 먼저, 둘 다 없을 때만 /search (TMAP POI, 쪽마다 1회). 경로는 출발·도착이 다 정해지면 POST /transit/routes 1회 (길찾기 화면과 같은 함수)
// 챗봇 루틴 브리핑(로그인): 기존 §9 GET /routines (DB) 로 고르고, 고른 루틴 1개만 GET /routines/{id}/status. 꺼짐·오늘 쉬는 요일이면 status 조회 안 함 (실시간 보정은 탑승 30분 전~10분 후만, 서버 규칙 그대로)
AssistantIntent = { "type", "route", "from", "to", "place" }
// type: route | bus | incident | briefing | guide | unknown. 기능마다 쓰는 칸만 채우고 나머지 null (route: from·to / bus: route·place / incident: place)
// 챗봇은 문장(띄어쓰기 있음)만 보내고, 한 낱말·unknown·204 는 키워드 규칙으로. route 는 입력 카드에 채우기만 (경로 찾기는 사용자가 누름)
```

## 13. 오류 코드
`UNAUTHORIZED` `FORBIDDEN` `VALIDATION_ERROR` `DUPLICATE_LOGIN_ID` `INVALID_CREDENTIALS` `USER_NOT_FOUND` `ROUTE_NOT_FOUND` `STOP_NOT_FOUND` `STATION_NOT_FOUND` `ROUTINE_NOT_FOUND` `ROUTINE_NO_ROUTE`(후보 노선 없음) `CHAT_TOO_FAR` `CHAT_TOO_FAST`(도배 방지, 429) `TOKEN_EXPIRED` `NOT_FOUND` `ROUTINE_NO_ROUTE`(후보 노선 없음) `CHAT_TOO_FAR` `SCHEDULE_NOT_FOUND` `KAKAO_LOGIN_FAILED
