# tools/data-collector — 마스터 데이터 수집 도구 (프로젝트와 독립)

서버 코드와 상관없이 **한 번 돌려서 CSV 를 만드는** 도구입니다. 결과 CSV 는 나중에 백엔드의
마스터 데이터 로더가 PostgreSQL 에 적재합니다.

## data/ 에 이미 들어 있는 것 (정리 완료, UTF-8)

| 파일 | 내용 | 출처 |
| --- | --- | --- |
| `stops.csv` | 서울·경기 정류장 45,818개 (stop_id=NODE_ID, stop_number=ARS_ID, 좌표, region) | 서울시·경기도 정류소 현황 |
| `seoul_route_stops.csv` | 서울 718개 노선의 정류장 순서 41,688행 | 서울시 노선별 정류소 (2026-09-02) |
| `seoul_routes.csv` | 서울 노선 ID → 노선번호 718개 | 위 파일에서 추출 |
| `gg_route_stops.csv` | 경기 4,549개 노선의 정류장 순서 241,468행 (원본 48만 행에서 중복 제거), 누적거리·상행/하행 포함 | 경기도 BMS 노선경유정류소정보 |
| `gg_route_ids.txt` | 경기 노선 ID 4,549개 — 아래 수집기의 입력 | 위 파일에서 추출 |
| `gg_route_ids_conflict.txt` | 같은 순번에 정류장이 두 가지로 기록된 노선 37개 (개편 이력 혼재) — 적재 후 API 로 덮어쓸 대상 | |

**아직 없는 것**: 경기 노선의 번호·기점·종점·배차. 아래 수집기로 받습니다 → `gg_routes.csv`

## collect_gg_routes.py — 경기 노선 기본정보 수집

노선 ID 하나당 API 1번 (`getBusRouteInfoItemv2`, 이미 승인된 "경기도_버스노선 조회" 서비스).
키 하나로 하루 1,000건이므로 **키 5개를 바꿔 가며 실행하면 하루에 끝**납니다.

```bat
cd tools\data-collector
python collect_gg_routes.py --key 첫번째키
python collect_gg_routes.py --key 두번째키      ← 받은 것은 건너뛰고 이어서
python collect_gg_routes.py --key 세번째키
...
python collect_gg_routes.py --status            ← 얼마나 남았는지
```

- Python 3.9 이상이면 되고 설치할 패키지는 없습니다.
- 키는 공공데이터포털 마이페이지의 **일반 인증키 (Decoding)** 를 넣습니다. Encoding 키를 넣으면
  `SERVICE_KEY_IS_NOT_REGISTERED` 오류가 납니다.
- 한도에 걸리면 `[중단] 일일 트래픽 한도 초과` 를 출력하고 멈춥니다. 다른 키로 다시 실행하면 그 자리부터 이어집니다.
- 중간에 Ctrl+C 로 끊어도 받은 것은 저장돼 있습니다.
- 결과: `data/gg_routes.csv` (엑셀에서 바로 열림), 실패 목록: `data/gg_routes_failed.txt`
  - "결과 없음" 은 폐지된 노선이라 정상입니다. 네트워크 오류 등은 `--retry-failed` 로 재시도.
- 호출 간격 기본 0.15초 → 1,000건에 약 2.5분.

## 전체 수집 순서 (키 3~5개, 하루)

경유정류소 CSV 는 운행 노선의 약 60%만 담고 있어서(2026-10 기준 운행 3,037개 중 1,216개 누락),
운행 노선 목록을 기준으로 빠진 것을 API 로 채웁니다. 모두 이미 승인된 "경기도_버스노선 조회" 서비스입니다.

```bat
:: 1) 운행 노선 목록 (호출 ~20건) → data/gg_route_list.csv
python collect_gg_routes.py --key 키1 --sweep

:: 2) 노선 정보 — 운행 노선 3,037개 중 아직 없는 것 (호출 ~1,250건, 키 2개)
python collect_gg_routes.py --key 키1 --active
python collect_gg_routes.py --key 키2 --active

:: 3) 정류장 순서 — 경유정류소 CSV 에 없는 운행 노선 (호출 ~1,216건, 키 2개) → data/gg_route_stops_api.csv
python collect_gg_routes.py --key 키3 --stations
python collect_gg_routes.py --key 키4 --stations

:: 4) 확인
python collect_gg_routes.py --status
```

- 모든 모드가 **이어받기**를 지원합니다. 한도에 걸리면 멈추고, 다음 키로 같은 명령을 다시 실행하면 그 자리부터 계속됩니다.
- `--sweep` 결과 파일
  - `gg_route_list.csv` : 운행 노선 전체 (ID·번호·유형·지역) — 2)·3) 의 입력
  - `gg_inactive_ids.txt` : 경유정류소 CSV 에만 있고 운행 목록에 없는 노선 → 폐지, 적재 시 제외
  - `gg_active_not_in_csv.txt` : 운행 중인데 경유정류소 CSV 에 없는 노선 → 3) 이 채움
- `gg_route_stops_api.csv` 에는 정류장 이름·번호·좌표도 함께 오므로, `stops.csv` 에 없는 정류장은 여기서 보충할 수 있습니다.
- "결과 없음"으로 기록된 노선은 API 쪽에 정보가 없는 것(대개 폐지 직전·임시 노선)이라 그대로 두면 됩니다.

## 결과 CSV 컬럼 (`gg_routes.csv`)

```
route_id, number, type_cd, type_name, region_name, district_cd, origin, destination,
up_first, up_last, down_first, down_last, peek_alloc(출퇴근 배차), npeek_alloc(평시 배차), company, collected_at
```

`type_cd` → 우리 유형 매핑: 11 광역직행 · 12 광역좌석 · 13 일반 · 14 광역급행 · 15 따복 · 16 경기순환 · 21/22 농어촌 · 30 마을
(백엔드 `GyeonggiBusClient.routeTypeText` 와 동일)

## (선택) 서울 노선 도로 형상 — 이례상황 겹침 판정 정밀도용

```bat
python collect_seoul_paths.py --key 서울키        → data/seoul_route_paths.csv (718건, 한 번에 끝)
python build_master.py                            → route_paths.csv 도 함께 생성
```
경기도는 형상 API 가 없어 정류장 직선 근사를 쓴다. 형상이 없어도 모든 기능은 동작한다.

## 백엔드용 파일 만들기 (수집이 끝난 뒤)

`build_master.py` 가 이 폴더의 수집 결과를 합쳐 백엔드가 읽는 3개 파일을 만듭니다.

```bat
python build_master.py
→ backend/src/main/resources/db/data/stops.csv, routes.csv, route_stops.csv (+ route_paths.csv 가 있으면)
```

서버를 다시 켜면 `MasterDataLoader` 가 바뀐 파일을 감지해 DB 를 갱신합니다 (`/api/health` 의 catalog 로 확인).
데이터를 새로 받을 때 순서: `--sweep` → `--active` → `--stations` → `build_master.py` → 서버 재시작.

## 정류장 근처 화장실 (build_toilets.py)

| 파일 (data/, 원본 그대로 · CP949) | 출처 | 이용 조건 |
| --- | --- | --- |
| `seoul_toilets.csv` | [서울시 공중화장실 위치정보](https://data.seoul.go.kr/dataList/OA-22586/S/1/datasetView.do) (서울 열린데이터광장, 2026-11-08 갱신분) | 공공누리 1유형 — 출처 표시 |
| `gg_toilets.csv` | [전국공중화장실표준데이터](https://www.data.go.kr/data/15012892/standard.do) 중 경기도분 (공공데이터포털) | 이용허락범위 제한 없음 |

```bat
python build_toilets.py
→ backend/src/main/resources/db/data/toilets.csv  (name,kind,region,address,open_hours,lat,lng)
```
- 이동화장실 제외, 좌표 없는 행 제외(경기 433행), 이름·좌표 같은 중복은 경기 최신 기준일 행만, **정류장(`db/data/stops.csv`) 300m 안**만 남긴다
- 서울 원본은 열 이름이 어긋나 있다: `소재지 용도` 열 = 휴무일, `소재지` 열 = 시설 종류. 휴무일은 `open_hours` 뒤에 `(휴무: …)` 로 붙인다
- 정류장 데이터를 새로 만들었으면(`build_master.py`) 이 스크립트도 다시 돌린다
