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
| GET | `/config/public` | `{ mapProvider:"tmap"\|"kakao", tmapAppKey, kakaoJsKey, kakaoLoginClientId, googleClientId, chatRadiusM:100, chatTtlHours:24 }` 브라우저 공개값만. `mapProvider` = 프론트가 띄울 지도 — `tdy.api.map-provider` 에 적은 쪽의 키가 있으면 그쪽, 아니면 키가 있는 쪽(둘 다 있으면 tmap). `kakaoLoginClientId` = 톡캘린더 연동용 카카오 로그인 REST 키, 비면 연동 꺼짐. `googleClientId` = 구글 캘린더 연동용 OAuth 클라이언트 ID(`tdy.api.google-client-id`), 비면 연동 꺼짐 |

## 1. 계정 (로그인·회원가입·비밀번호 찾기·설정 화면)
| Method | Path | Body | 응답 |
| --- | --- | --- | --- |
| GET | `/auth/check-id?loginId=` | | `{ available: true }` 회원가입 "중복 확인" |
| POST | `/auth/signup` | `{ loginId, password, email, agreeLocation }` | `201 { accessToken, user }` 가입 즉시 로그인. `nickname` 은 선택(최대 10자) — 회원가입 화면에서는 보내지 않고, 비면 **아이디를 닉네임으로** 넣는다 |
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
| GET | `/search` | `q`, `lat`,`lng`(거리순) | `{ routes:Route[], stops:Stop[], stations:Station[], places:Place[] }` 각 최대 20. `stops[].direction` 에 **방면**(그 정류장 다음 정류장 이름, 가장 많은 노선 기준 — 종점이면 null)을 채운다 |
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
| GET | `/stops` | `lat`,`lng`,`radius`(기본 500, 최대 3000), `withDirection`(기본 false) | `Stop[]` 거리순, 최대 400개. 프론트는 화면 범위(줌)에 맞춰 radius 를 보내고, 줌 13 미만에서는 조회하지 않음. `withDirection=true` 면 정류장마다 `direction`(그 정류장을 지나는 노선들의 **다음 정류장** 중 가장 많이 나오는 이름)을 채워 준다 — 같은 이름 정류장(구로구청 6개 등)을 방면으로 구분하는 용도. 쿼리가 하나 더 들어가므로 지도 마커 조회에서는 쓰지 않는다 |
| GET | `/stops/{stopId}` | `withDirection`(기본 false) | `Stop + { routes: Route[], subway: Station\|null }` 같은 이름 지하철역이 150m 안에 있으면 subway. `withDirection=true` 면 `direction`(다음 정류장 이름)도 채운다 — 메신저가 100m 밖에서 열어 본 정류장의 방향을 알려 줄 때 |
| GET | `/stops/{stopId}/arrivals` | `type`=`ALL\|EXPRESS\|LOCAL` | `{ stopId, arrivals: Arrival[], updatedAt, stale }` **노선당 1건**(가장 빨리 오는 차). 접근 중인 차가 없는 노선도 `status:"NO_BUS"` 로 포함(맨 뒤). 도착 빠른 순. 도착 시간은 공공데이터 **도착정보 API** 값(정류장 1건 조회, 30초 기억)이고, 호출이 실패하면 모든 노선이 `status:"CALL_FAILED"` + `stale:true` |

```json
Arrival = { "routeId","number","type","typeGroup","destination",
            "vehicleId", "stopsBefore":2, "whereStopName":"장릉입구", "arrivalSec":180, "arrivalAt",
            "nextArrivalSec": 840 | null,                       // 다음 차 (도착정보 API 의 2번째 차, 없으면 null — 배차 간격으로 추정하지 않음)
            "remainSeat": 9 | null, "predictedSeat": 2 | null, "congestion":"여유"|"보통"|"혼잡"|null,
            "warn": true,                                       // warn: predictedSeat ≤ 3 → "만석 임박"
            "alternatives": [ { "number":"G6005","arrivalSec":420,"predictedSeat":18 } ],   // warn 일 때 같은 목적지 대안 ≤2
            "status": "ARRIVING" | "DEPOT" | "NO_BUS" | "NO_INFO" | "CALL_FAILED",
            "failReason": "QUOTA_EXCEEDED" | "KEY_NOT_REGISTERED" | "API_ERROR" | null }   // CALL_FAILED 일 때만 (한도 초과 / 미등록 키 / 그 밖의 오류)
            // NO_INFO: 도착정보 API 응답에 이 노선이 없음 → "도착 정보 없음" / CALL_FAILED: 도착정보 API 호출 실패 → "호출 실패". 둘 다 다른 값으로 대신 계산하지 않는다
            // DEPOT: 이 정류장이 노선의 1~2번째(기점)라 앞차가 없음 = 차고지 출발 대기 / NO_BUS: 접근 중인 차 없음. 둘 다 arrivalSec·stopsBefore·vehicleId·좌석 = null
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
| GET | `/routes/{routeId}/buses` | `{ routeId, buses: Bus[], updatedAt, stale }` — 조회 실패 시 60초 안의 마지막 값은 `stale:true` 로, 그보다 오래됐으면 `buses: []` + `stale:true` (호출 실패) |
| GET | `/routes/{routeId}/path?fromStopId&toStopId` | `{ points:[{lat,lng}], fromStop?, toStop? }` 형상(route_paths, 서울만)이 없으면 정류장 직선. from/to 를 주면 그 구간만 잘라 주고 양 끝 정류장 정보 포함 |
| GET | `/routes/{routeId}/incidents` | `IncidentImpact[]` 오늘 이 노선에 걸린 이례상황 |
| GET | `/routes/candidates?fromStopId&toStopId` | `Route[]` 두 정류장을 모두 지나는 노선 (정류장 상세용) |
| GET | `/routes/candidates/legs?fromStopId&toStopId` | `LegRoute[]` 승차→하차 정류장을 **순서대로** 지나는 노선, 순번 포함 — 예전 루틴 등록의 "+ 노선 추가" 용. **지금 화면에서는 쓰지 않는다**(노선 추가 기능을 없앴다, 엔드포인트는 남아 있음) |
| GET | `/stream/routes/{routeId}` | SSE event `buses` = `/buses` 응답. 30초 |

```json
RouteStop = { "stopId","seq","name","stopNumber","lat","lng","direction":"상행"|"하행"|"회차"|null, "distM" }
Bus = { "vehicleId","plateNo","lat","lng","stopSeq","stopId","remainSeat","congestion","lowFloor","doubleDecker" }   // doubleDecker: 2층버스 여부 (경기 API 차종 plateType 4) — 좌석 예측 모델용. 총 좌석 수는 API 가 차량별로 주지 않아 내려주지 않고 화면에도 표시하지 않는다   // plateNo: API 가 0/빈값이면 "차량 {vehId}" 로 대체
```

## 5. 좌석 예측 (FR-05)
| GET | `/predictions?routeId&vehicleId&targetStopId` | `{ vehicleId, currentSeat, predictedSeat, confidence, modelVersion, predictedAt }` `tdy.ai.enabled=true` 면 좌석 예측 AI 서버(TDY_ai)를 HTTP 로 불러 계산한다(`modelVersion:"tdy-ai-http"`). AI 가 예측할 수 없으면(지원하지 않는 노선·수요 데이터 없음·좌석 정보 없음·AI 서버 장애) `predictedSeat` = null — `Arrival.predictedSeat` 도 같다 |
| GET | `/predictions/hourly?routeId&stopId` | `{ hours:[{hour, avgSeat, level}] }` |
| GET | `/predictions/about` | `{ modelVersion, trainedAt, factors:[...], accuracy:{mae} }` "예측은 어떻게 계산되나요" 화면 |

## 6. 지하철 (지하철역 상세)
| GET | `/stations?q` · `/stations?lat&lng&radius` | `Station[]` |
| GET | `/stations/{stationId}` | `Station + { nearbyStops: Stop[] }` |
| GET | `/stations/{stationId}/arrivals` | `{ arrivals:[{ line, direction, destination, arrivalSec, congestion? }], updatedAt, stale }` |

## 7. 대중교통 경로 (경로 안내·경로 지도·루틴 후보)
| POST | `/transit/routes` | `{ start:{lat,lng,name}, end:{lat,lng,name}, departAt? }` → `{ itineraries: Itinerary[], incidents: IncidentImpact[], source:"KAKAO"|"TMAP"|"MOCK", delays: { "<경로 id>": 분 } }` |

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
  "march": true|false,               // 행진·행사 코스처럼 움직이는 행렬인지
  "controlLevel": "NONE"|"PARTIAL"|"FULL"|null,  // 통제 수준: 통제 없음 | n차선 통제 | 전면통제(편도 全차로, 차로 표기 없는 행사 코스·통제구간 포함). SPATIC 만 채우고 그 밖은 null
  "affectedRouteIds":[...] }
IncidentImpact = { "incidentId","kindLabel","title","startsAt","endsAt","routeId","number","type":"광역직행"(노선 유형 — 번호 배지 색용),
                   "fromStop":{stopId,name,seq}, "toStop":{stopId,name,seq}, "detourText", "controlLevel":"NONE"|"PARTIAL"|"FULL"|null }
delays (경로 검색): 이례상황 때문에 더 걸리는 시간(분). 0분인 경로는 없다. 버스 구간(대표 노선)만, 구간 시간을 정류장 수로 나눠 영향 구간에 든 정류장만큼,
이례상황 시간이 그 구간을 지나는 시간대와 겹칠 때만, 통제 수준이 있는 이례상황(SPATIC)만 계산한다. 느려지는 정도는 `tdy.incident.slow-pct`(none 10 / partial 30 / full 50 %, 임시값) —
p% 느려짐 = 그 부분 시간이 1/(1−p) 배(50% → 2배). 겹치면 큰 값 하나. 화면은 "20분 + 10분" 으로 보여 준다.
IncidentImpact 는 "노선이 범위를 지나는 구간" 하나다 — 순환·왕복 노선은 같은 incidentId·routeId 로 구간(fromStop~toStop)이 다른 항목이 여러 개 올 수 있다.
지도 표시: 테두리 없는 반투명 붉은 면 (POINT 원 / buffer 폴리곤). 반경은 원천별: SPATIC 은 통제 수준별(`tdy.incident.spatic-point-radius-m` 지점 none 150 / partial 300 / full 500, `spatic-line-radius-m` 도로를 따라 그린 선 none 100 / partial 150 / full 250 — 모두 임시값), TOPIS 는 300m(`topis-radius-m`), 인파는 묶인 정류장을 덮는 250~800m.
원천: SPATIC(서울경찰청 교통정보센터 "행사 및 집회" 글 크롤러 `SpaticProtestSource`, 기동 시·매시 5분·07:45 — 집회 POINT/구간 LINE, 행진·행사 코스는 카카오 도보경로로 도로를 따라 그린 LINE, kind PROTEST/EVENT/CONTROL) · TOPIS(서울시 실시간 돌발정보, 5분마다, 키 필요 — `TopisAccCollectJob`) · ITS(키 필요). 시연용 DUMMY·CSV 는 제거됨. SPATIC 과 TOPIS 에 같은 집회가 둘 다 올 수 있음(중복 정리는 추후)
정책: 지연 분·범위를 (행진 여부 × 통제 수준) 규칙표로 정하는 것은 설계 중. 그때까지 "이례상황 있음" 수준으로만 안내하고 알람은 당기지 않는다.
```

## 9. 루틴 🔒 (내 루틴·루틴 등록·위젯·알림) — v3: 장소 → 장소 + 경로 스냅샷
| Method | Path | Body | 응답 |
| --- | --- | --- | --- |
| GET | `/routines` | | `Routine[]` |
| POST | `/routines/candidates` | `{ from:Place, to:Place }` | `TransitResponse` (§7, 버스 시작 먼저) — 등록 화면 2단계. **카카오 호출은 여기서만** |
| POST | `/routines/preview` | `RoutineInput` | `RoutinePreview` 등록 화면 "예상 알림" (저장 안 함, 시간표 기준 — 도착정보 API 를 부르지 않는다. 버스는 탑승 30분 전부터 도착정보로 다시 정해진다) |
| POST | `/routines` | `RoutineInput` | `201 Routine` |
| PUT | `/routines/{id}` | `RoutineInput` | `Routine` (장소를 바꾸면 프론트가 candidates 를 다시 받아 재선택). 탑승 시각·요일·알림 분·도보 보정·경로가 바뀌어 알림 시각이 달라지면 오늘의 발송 기록을 지워 알림이 다시 울린다 |
| PATCH | `/routines/{id}/enabled` | `{ enabled }` | `Routine` |
| PATCH | `/routines/{id}/show-on-map` | `{ showOnMap }` | `Routine` 지도 메인에 이 루틴 경로를 항상 표시 (루틴별 on/off, 전체 on/off 는 프론트가 루틴마다 호출) |
| DELETE | `/routines/{id}` | | `204` |
| GET | `/routines/{id}/status` | | `RoutineStatus` |
| POST | `/routines/{id}/target` | `{ itineraryId, routeId? }` | `RoutineStatus` 오늘만 대상 경로(및 첫 버스 구간 노선) 변경. **지금 화면에서는 쓰지 않는다**(위젯을 시안대로 바꾸며 칩을 뺐다) |
| POST | `/routines/{id}/departed` | | `RoutineStatus` "출발했어요". **지금 화면에서는 쓰지 않는다**(위젯 단계는 출발·탑승 시각으로 바뀐다) |
| POST | `/routines/{id}/boarding` | `{ result:"BOARDED"\|"MISSED"\|"SKIPPED", lat?, lng? }` | `{ result, alternative: Itinerary\|null }` MISSED + failoverTransit 면 현재 위치→도착 장소 대안 |

```json
Place = { "name":"집 (고촌)", "lat", "lng" }
RoutineInput = { "name":"출근", "from":Place, "to":Place,
  "itineraries":[ { "itinerary": Itinerary,                       // candidates 가 준 경로를 그대로 (스냅샷)
                    "selectedRouteIds": { "1":["232000073"] } } ],  // 구간 index → 고른 노선 ID (비면 매칭된 노선 전부)
  "boardTime":"09:00", "walkAdjustMin":0, "notifyMin":10, "days":["MON","TUE","WED","THU","FRI"],
  "widgetStartTime":"08:30", "departAlarm":true, "boardingCheck":true, "failoverTransit":true, "alightAlarm":true, "showOnMap":true, "enabled":true }
  itineraries[].itinerary 는 candidates 응답을 그대로 쓰되, 버스 구간 routes[] 에 /routes/candidates/legs 로 받은 LegRoute 를 더 넣을 수 있다 (사용자 수정)
Routine = RoutineInput − itineraries + { "id", "from":Place, "to":Place, "alarmTime":"08:40" (시간표 기준 추정. 버스 루틴의 실제 알림 시각은 탑승 30분 전부터 도착정보로 정해진다),
  "departSentAt":"2026-11-16T08:40:00+09:00"|null (오늘 출발 알림을 보낸 시각 — 앱이 열려 있으면 이 값을 보고 푸시와 별개로 화면에서 울린다),
  "incidents": IncidentImpact[] (오늘 탑승 구간에 걸리고 이동 시간대와도 겹치는 이례상황 — 목록 카드·드로어 표시. 이동 시간대 = 희망 탑승 시각 − 첫 도보 ~ + 전체 소요 시간, 앞뒤 10분 여유. 오늘이 루틴 요일이 아니면 빈 배열),
  "itineraries":[ RoutineItinerary ] }
RoutineItinerary = { "id", "priority", "firstMode", "summary":"1004 · 환승 0회", "totalMin","transfers","fare",
  "walkToFirstMin","walkFromLastMin", "firstStopId","lastStopId","lastLat","lastLng", "itinerary":Itinerary, "selectedRouteIds":{...},
  "delayMin": 분 (응답 전용 — 오늘 이례상황 때문에 더 걸리는 시간. §7 delays 와 같은 계산, 출발 = 희망 탑승 − 첫 도보. 오늘이 루틴 요일이 아니면 0. 알림 시각은 당기지 않는다) }
RoutinePreview = { "targetIndex", "targetRouteId", "busArrivalAt", "departBy", "alarmAt",
  "perItinerary":[ { "index","firstMode","summary","routeId","number","busArrivalAt","departBy" } ] }
RoutineStatus = { "routine":Routine, "today":"2026-11-03",
  "phase":"IDLE"|"WIDGET"|"ALARM_SENT"|"DEPARTED"|"ARRIVING"|"BOARDING_CHECK"|"DONE",
  "targetItineraryId", "targetRouteId", "targetOverridden":false,
  "candidates":[ { "itineraryId","firstMode","summary", "busArrivalAt","departBy", "isTarget","recommended","reason",
                   "routes":[ { "routeId","number","typeGroup","arrival":Arrival|null,"busArrivalAt","isTarget","recommended","reason" } ] } ],
  "alarmAt","departBy","busArrivalAt", "incidents": IncidentImpact[], "updatedAt","stale",
  "arrivalInfo":"REALTIME"|"ESTIMATE"|"NO_INFO"|"CALL_FAILED"|"TIMETABLE" }
  // arrivalInfo — REALTIME: 도착정보 API 로 탈 버스를 정함 / ESTIMATE: 실시간 구간 전 — 시간표(첫차 + 배차 간격) 추정 시각. 이 상태에서는 푸시를 보내지 않는다
  //   NO_INFO(버스 도착 정보 없음) · CALL_FAILED(도착정보 API 호출 실패): 실시간 구간 안에서만. busArrivalAt = null, alarmAt·departBy 는 희망 탑승 시각 기준 (= boardTime − 도보 − notifyMin). 시간표로 대신하지 않는다
  //   TIMETABLE: 지하철로 시작하는 경로
알람 규칙 A′(확정): 선택 경로마다 —
  첫 구간 BUS  : 그 구간에서 고른 노선들 각각 "희망 탑승 시각 이전 마지막 버스"(탑승 30분 전까지는 시간표 추정, 30분 전부터 도착정보 API 로 찾음 — 4번째 차까지. 도보+알림 분이 길면 그만큼 더 일찍 시작) 중 가장 늦게 오는 것 = 그 경로의 대상 버스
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
             "lead": 분(0~120, 기본 5 — 출발 알림을 출발 시각보다 몇 분 먼저), "src":"직접"|"google"|"kakao"(어디서 온 일정인지),
             "gcalId"?(구글 캘린더 일정 id), "kcalId"?(톡캘린더 일정 id), "gcalLoc"?(가져온 캘린더의 장소 원문), "createdAt",
             "leadSentAt": ISO|null(출발 알림을 보낸 시각), "delayMin": 분(오늘 일정이고 경로가 있으면 이례상황 때문에 더 걸리는 시간 — §7 delays 와 같은 계산, 그 밖은 0) — 응답 전용, 서버가 채움 }
```
from/to/itinerary 는 서버가 해석하지 않고 보낸 JSON 그대로 저장·반환한다.
알림(`ScheduleAlarmScheduler`, 매분): `on` 이 켜진 일정에 출발 알림(출발 `lead` 분 전, 놓쳐도 출발 5분 뒤까지)을 한 번 보낸다.
PUT 으로 날짜·시각·`lead` 를 바꾸면 발송 기록이 지워져 다시 울린다. 전달은 웹 푸시(§10) + 앱이 열려 있으면 프론트가 `leadSentAt` 을 보고 화면에서 울린다.
예전의 미리 알림(`pre`, `preSentAt`)은 출발 알림과 역할이 겹쳐 없앴다 — 필드는 응답에 남아 있지만 쓰지 않는다(알림을 보내지 않는다).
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
payload: `{ type:"DEPART"|"BOARDING_CHECK"|"INCIDENT"|"SCHEDULE_DEPART"|"CHAT_HELPFUL"|"CHAT_WEEKLY"|"TEST", title, body, routineId, url }`
루틴 알림은 `url:"/notification/{routineId}"`. 일정 알림(`SCHEDULE_*`)은 `routineId` 가 null 이고 `url:"/schedules/{id}/map"`(경로를 안 고른 일정은 `"/schedules"`).
메신저 알림(§12-1)은 `routineId` 가 null 이고 `url` 이 `/chat/{stopId}`(도움 알림) 또는 `/chat`(주간 요약)이다.
푸시는 그 계정으로 알림을 켠 브라우저(구독)가 있어야 전달된다. 로그인할 때 브라우저에 알림 권한이 이미 있으면 프론트가 자동으로 구독을 등록한다.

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
- `GET /chat/templates` → `{ kinds: KindOption[], templates: ChatTemplate[] }` 글쓰기 선택지 — 직접 쓸 때 고르는 **종류**와 **원탭 문구**. 둘 다 서버가 소유한다(유효시간을 서버가 정하므로 프론트가 하드코딩하지 않는다). `kinds` 의 첫 번째가 기본값(`FREE`)
- `POST /chat/messages/{id}/like` 🔒 → `ChatLikeResult` 👍 도움됐어요. 한 계정이 한 글에 한 번, 내 글·유효시간이 지난 제보는 `CHAT_LIKE_NOT_ALLOWED`
- `DELETE /chat/messages/{id}/like` 🔒 → `ChatLikeResult` 👍 취소 (화면에서 한 번 더 누르면). 누른 적이 없어도 200(현재 수를 그대로), **유효시간이 지난 글도 취소는 된다** — 막으면 잘못 누른 채로 갇힌다
- `DELETE /chat/messages/{id}` 🔒 → `{ id, deleted:true }` **내가 쓴 글 지우기**. 글쓴이 본인만(남의 글은 `FORBIDDEN`), 되돌리기는 없다. 그 글에 달린 👍 도 함께 지운다(지운 글로 광고 제거권이 계속 쌓이지 않게). 주간 요약의 "제보 n건" 은 이미 센 값이라 줄이지 않는다
- `GET /chat/me` 🔒 → `ChatMe` 내 참여 상태. **신뢰도 점수는 내려주지 않는다**(사용자에게 숫자를 보이지 않는 규칙) — 구간과 제한·광고 제거권만
- 화면의 필터 칩은 **내 위치 100m 안의 정류장** — 기존 `GET /stops?lat&lng&radius=100` 을 그대로 쓰고, 글 수는 `stops/active` 와 맞춘다
- WebSocket STOMP `/ws`: 구독 `/topic/chat/stop/{stopId}`, `/topic/chat/all`(둘 다 `mine:false`), `/topic/chat/likes`(👍 수 변화 `{ id, likeCount, liked:false }`), `/topic/chat/deleted`(글쓴이가 지운 글 `{ id }` — 보고 있던 사람 화면에서도 사라진다); 전송 🔒 `/app/chat` `{ stopId, content, kind, lat, lng }` — `kind` 는 직접 쓸 때 고른 종류(없으면 `FREE`)
- 보낸 사람에게는 같은 글을 `/user/queue/chat` 으로 한 번 더 보낸다(`mine:true`). 브로드캐스트에는 작성자를 알 수 있는 값이 없으므로(익명, `userId` 비공개) 화면은 이 사본으로 "내 글"을 판단한다 — 닉네임·내용 비교 같은 추측을 쓰지 않는다
- 규칙: 사용자 위치와 정류장 거리 ≤ **100m** 아니면 `CHAT_TOO_FAR`(전송 시점에 서버가 다시 계산, 좌표가 없으면 거부). 닉네임은 **(사용자, 정류장, 날짜)마다 랜덤 생성**(예: "파란우산")되어 같은 날 같은 정류장에서는 유지. 24시간 지난 글은 숨김(배치 삭제).
- 입력 제한: 최대 **200자**(`tdy.chat.max-length`, 넘으면 `VALIDATION_ERROR`), 제어문자 제거 + `<` `>` 전각 변환. 도배 방지 — 연속 전송 최소 3초·분당 10건(사용자 단위), **같은 정류장에 같은 내용 60초**(사용자·정류장 단위 — 원탭 문구가 고정이라 옆 정류장에서는 막지 않는다) (`tdy.chat.min-interval-seconds` / `max-per-minute` / `same-content-seconds`), 걸리면 `CHAT_TOO_FAST`

```json
ChatMessage = { "id","stopId","stopName","stopNumber","nickname","avatarColor","content","createdAt","mine":false,
                "kind":"PASS"|"SEAT"|"CROWD"|"FREE", "validMin":3, "likeCount":0, "liked":false,
                "verified":false, "folded":false }
// stopNumber = 정류장 기둥에 적힌 번호. 같은 이름 정류장이 여러 개일 때(예: 구로구청) 화면이 "구로구청 17111" 처럼 구분해 보여 준다
// kind·validMin: 글 종류와 유효시간(분). 지나면 화면이 흐리게 + "지난 정보", 👍 도 받지 않는다
// liked: 요청한 사람이 👍 을 눌렀나 (비회원·브로드캐스트는 false)
// verified: 작성자 신뢰도 80~100 → 닉네임 옆 ✓ / folded: 30~49 → 글을 접어서 표시 (점수 자체는 내려주지 않는다)
KindOption     = { "kind":"INFO","label":"정보글","validMin":10 }   // 직접 쓸 때 고르는 칩 (일반글 / 정보글 둘뿐)
ChatTemplate   = { "kind","label":"만석이에요","needsRoute":true,"validMin":5 }
// needsRoute 면 그 정류장의 광역(EXPRESS) 노선을 고른 뒤 "{번호}번 {label}" 로 보낸다 (광역버스가 서지 않는 정류장에서는 숨긴다)
ChatLikeResult = { "id", "likeCount", "liked" }
ChatMe = { "band":"VERIFIED"|"NORMAL"|"LIMITED"|"CHIP_ONLY", "freePostsLeft": 3|null, "writeBlockUntil": null,
           "adFree": false, "adFreeNeed": 18, "likes7d": 12, "likes30d": 40, "weekPosts": 3, "weekHelped": 12 }
// freePostsLeft: null = 제한 없음 / 0 = 지금은 원탭 제보만. writeBlockUntil: 도배 제재가 풀리는 시각
```


### 12-1. 참여 피드백·신뢰도 (규칙 문서 "정류장 메신저 참여·신뢰도 규칙", 2026-11-17)
포인트 없이 **"내 제보가 누군가에게 도움이 됐다"는 피드백과 광고 제거권**으로 참여를 끌어낸다. 보상을 노린 부계정·도배 동기가 없어 악용 방지 장치도 가볍다.
수치는 모두 초기값(`tdy.chat.*`)이고 베타 운영 후 조정한다.

**글 종류와 유효시간** — 유효시간이 지나면 화면에서 흐려지고 "지난 정보" 가 붙으며 👍 을 더 받지 못한다. 글 순서는 **항상 최신순**(신뢰도와 무관).

종류를 정하는 방법은 두 가지다.
- **원탭 문구와 글자가 같으면** 서버가 그 문구의 종류로 고정한다 (클라이언트가 뭘 보내든 무시 → 위장 불가)
- **직접 쓴 글은 쓴 사람이 고른다** — 입력창 위 종류 칩 **둘**(`일반글`·`정보글`, 기본 일반글). 서버는 글 내용으로 종류를 알 수 없고, 그렇다고 전부 24시간으로 두면 `정류장에 사람 별로 없어요` 같은 제보가 하루 종일 멀쩡해 보인다. 쓴 사람에게 "혼잡도냐 좌석이냐" 까지 묻지는 않는다 — 유효시간이 걸리는지만 정하면 된다

원탭 문구를 누르면 **바로 전송하지 않고 입력창에 들어간다**(종류는 정보글로 바뀐다). 그대로 보내면 서버가 문구를 보고 더 정확한 종류(`CROWD`·`SEAT`·`PASS`)로 고치고, 고쳐 쓰면 직접 쓴 정보글(`INFO`)이 된다.

종류를 바꿔 **자유글 제한을 피할 수는 없다.** 제한(하루 3개·신뢰도 0~29 금지)은 고른 종류가 아니라 **"원탭 문구와 글자가 다른 글인가"**(`chat_messages.typed`)로 건다.

| kind | 문구 | 유효시간 | 지난 뒤 |
| --- | --- | --- | --- |
| `PASS` | "{번호}번 방금 지나갔어요" | 3분 | 흐리게 + "지난 정보" |
| `SEAT` | "{번호}번 만석이에요" | 5분 | 흐리게 + "지난 정보" |
| `CROWD` | "정류장에 사람이 많아요/한산해요", "{번호}번 줄이 길어요" | 10분 | 흐리게 + "지난 정보" |
| `INFO` | 직접 쓴 정보글 (쓴 사람이 "정보글" 을 고름) | 10분 | 흐리게 + "지난 정보" |
| `FREE` | 직접 쓴 일반글 | 24시간 | 삭제 (`ChatCleanupJob`) |

**집계는 종류를 가리지 않는다.** 원탭이든 직접 쓴 글이든 받은 👍 은 똑같이 도움 알림·광고 제거권·주간 요약에 들어간다 — `정류장에 사람 별로 없어요` 처럼 손으로 쓴 쪽이 더 좋은 제보일 수 있는데, 글자가 다르다는 이유로 손해를 보면 아무도 직접 쓰지 않는다. **잡담은 👍 를 못 받으므로 저절로 걸러진다.** 종류가 정하는 것은 **유효시간뿐**이다(직접 쓴 글은 종류를 알 수 없어 24시간).

**👍 도움됐어요** — 글마다 버튼, 한 계정이 한 번(잘못 눌렀으면 한 번 더 눌러 취소). 👍 이 **10개 단위**를 넘으면 작성자에게 `CHAT_HELPFUL` 푸시("n명에게 도움이 됐어요"), 광고 제거까지 10개 이하가 남았으면 "광고 제거까지 👍 n개 남았어요" 를 함께 보낸다. 10개 미만이면 알림이 없다. 취소로 수가 줄었다 다시 올라도 알림은 다시 가지 않는다(`notified_likes` 가 최고 기록을 들고 있다). 이미 올라간 신뢰도도 되돌리지 않는다. 매주 월요일 09:00 에는 `CHAT_WEEKLY` 주간 요약("제보 n건 · n명에게 도움", `ChatWeeklyJob`).

**광고 제거권** — 포인트 교환 없이 바로 적용. 최근 **7일 👍 30개** 또는 **30일 100개**. 받은 👍 을 종류 구분 없이 세되 **두 계정이 서로 주고받은 👍 은 제외**하며, 신뢰도 50 이상인 계정만 대상이다. 기간을 끊어 주는 방식이 아니라 **최근 7·30일을 계속 보는 방식**이라 조건을 만족하는 동안 적용된다. ⚠️ 앱에 아직 광고 영역이 없어 `adFree` 는 상태만 계산되고 실제로 숨기는 광고는 없다.

**신뢰도 구간** (0~100, 모두 50에서 시작, 숫자는 비공개)

| 구간 | band | 혜택·제한 |
| --- | --- | --- |
| 80~100 | `VERIFIED` | 닉네임 옆 ✓ |
| 50~79 | `NORMAL` | 일반 |
| 30~49 | `LIMITED` | **직접 쓴 글** 하루 3개, 글을 접어서 표시(눌러야 펼쳐짐), 광고 제거권 집계 제외 |
| 0~29 | `CHIP_ONLY` | 원탭 문구만 가능 (직접 쓰면 `CHAT_FREE_LIMIT`) |

**제재·회복** — 같은 내용을 5분 안에 3회 올리려 하면 신뢰도 −5 + 글쓰기 30분 제한(`CHAT_WRITE_BLOCKED`). 회복은 ① 검증된 제보 1건당 +1(하루 최대 +5) ② 패널티 없이 7일을 보내면 +3(시작 점수 50까지만 = 회복). 0~29 에서도 원탭 제보는 막지 않아 다시 올라올 길을 남겨 둔다.
- 추정: "검증" 수단이 따로 없으므로 **글이 👍 10개를 넘는 순간**을 맞는 제보로 확인된 것으로 본다(도움 알림과 같은 기준).
- 미구현: "신고 누적으로 숨김 처리된 글 −10" — 신고 기능과 운영자 검토 화면이 없어 넣지 않았다.

## 13. 챗봇 (TDY 교통 도우미, 지도 우측 하단 아이콘)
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
// arrival 은 §3 Arrival 그대로 (nextArrivalSec = 다음 차). status NO_BUS/DEPOT/NO_INFO/CALL_FAILED 이면 도착 시간·좌석 null. alternatives 는 항상 빈 배열
// 챗봇 검색은 DB 전용 GET /stops?q= · /routes?number= 를 쓰고, 고른 뒤 /stops/{id}(노선 목록) · /routes/{id}(정류장 목록) 을 쓴다
// 챗봇 이례상황은 기존 §8 GET /incidents?active=true · /routes/{id}/incidents 를 쓴다 (DB, 외부 호출 없음. 장소 거르기는 프론트에서)
// 챗봇 경로 찾기: 출발·도착을 한 번에 입력. 장소는 쪽마다 GET /stations?q= · /stops?q= (DB) 먼저, 둘 다 없을 때만 /search (TMAP POI, 쪽마다 1회). 경로는 출발·도착이 다 정해지면 POST /transit/routes 1회 (길찾기 화면과 같은 함수)
// 챗봇 루틴 브리핑(로그인): 기존 §9 GET /routines (DB) 로 고르고, 고른 루틴 1개만 GET /routines/{id}/status. 꺼짐·오늘 쉬는 요일이면 status 조회 안 함 (실시간 보정은 탑승 30분 전~10분 후만, 서버 규칙 그대로)
AssistantIntent = { "type", "route", "from", "to", "place" }
// type: route | bus | incident | briefing | guide | unknown. 기능마다 쓰는 칸만 채우고 나머지 null (route: from·to / bus: route·place / incident: place)
// 챗봇은 문장(띄어쓰기 있음)만 보내고, 한 낱말·unknown·204 는 키워드 규칙으로. route 는 입력 카드에 채우기만 (경로 찾기는 사용자가 누름)
```

## 14. 오류 코드
`UNAUTHORIZED` `FORBIDDEN` `VALIDATION_ERROR` `DUPLICATE_LOGIN_ID` `INVALID_CREDENTIALS` `USER_NOT_FOUND` `ROUTE_NOT_FOUND` `STOP_NOT_FOUND` `STATION_NOT_FOUND` `ROUTINE_NOT_FOUND` `ROUTINE_NO_ROUTE`(후보 노선 없음) `CHAT_TOO_FAR` `CHAT_TOO_FAST`(도배 방지, 429) `CHAT_WRITE_BLOCKED`(도배 제재 중, 429) `CHAT_FREE_LIMIT`(신뢰도 구간의 자유글 제한, 403) `CHAT_LIKE_NOT_ALLOWED`(내 글·지난 정보, 400) `TOKEN_EXPIRED` `NOT_FOUND` `ROUTINE_NO_ROUTE`(후보 노선 없음) `CHAT_TOO_FAR` `SCHEDULE_NOT_FOUND` `KAKAO_LOGIN_FAILED
