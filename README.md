# 탈때야 (TDY) v3

프로토타입(`docs/prototype.html`) 디자인으로 다시 설계한 버전. 광역버스 잔여좌석 예측 + 출퇴근 루틴 알림 + 이례상황 경고.

| 폴더 | 내용 | 여는 도구 |
| --- | --- | --- |
| `backend/` | Spring Boot 3 · Java 21 · MyBatis · PostgreSQL(tdy3) · Flyway | VS Code (Eclipse 도 가능) |
| `frontend/` | Vue 3 · Vite · Pinia · TMAP — **PC 웹 버전**(좌측 레일 + 420px 패널 + 지도 스테이지 — 화면이 좁으면 패널 320~380px 로 줄어듦, 최소 폭 760px). 앱(모바일) 버전은 별도 프로젝트 `tdy3-app` | VS Code |
| `tools/data-collector/` | 마스터 데이터(노선·정류장·정류장 순서·형상) 수집 | Python |
| `docs/` | 요구사항정의서, 프로토타입, **API.md**, DB.md, DESIGN.md | — |

실행은 `실행방법.txt`. **가장 쉬운 방법: `setup.bat`(처음 한 번) → `start.bat`(매번), 끄기 `stop.bat`.** VS Code 로 `tdy3` 폴더를 열고 F5 → **★ 백엔드 + 프론트엔드 같이 실행** (설정은 `.vscode/`). v1 은 `../tdy` 에 그대로 있다.

팀 작업 규칙은 `CLAUDE.md`(Claude Code 가 읽음)와 `docs/협업가이드.md`(사람이 읽음).

## 확정된 규칙 (v3)
- 경로 탐색: 카카오맵 REST(대중교통 + 도보). 지도·장소 검색은 TMAP. 버스 구간의 노선 묶음 중 "가장 빨리 오는 버스"가 대표
- 루틴: 출발 장소 → 도착 장소, 카카오 경로를 여러 개 선택해 스냅샷 저장. 알람 규칙 A′ — 경로마다 "희망 탑승 시각 이전 마지막 버스 − 도보", 그중 **가장 늦게 나가도 되는 경로** 기준. 알림 화면에서 경로·노선 즉시 변경 가능. 지하철 시작 경로는 임시로 배차 간격 가정
- 하차 알림: 앱이 켜져 있을 때 GPS 로 마지막 하차 정류장 300m 진입 시 로컬 알림
- 이례상황: 출처 어댑터(SPATIC 집회 크롤링 + TOPIS 실시간 돌발 → ITS)로 확장. 지연 분·범위는 (행진 여부 × 통제 수준) 규칙표로 정할 예정 — **설계 진행 중**
- 익명 메신저: 정류장 100m 안에서만 글쓰기, 닉네임은 (사용자·정류장·날짜)마다 랜덤, 24시간 후 삭제

## GitHub 에 처음 올리기 (저장소 소유자 1명만, 한 번)
이 폴더가 그대로 저장소 루트다. **키 파일(`backend/application-local.yml`)·빌드 산출물·`node_modules`는 `.gitignore` 로 빠지니 그대로 올려도 된다.**
```
cd (이 폴더)                      :: 한글·공백 없는 경로 권장 (예: C:\dev\tdy3)
git init -b main
git add .
git status                        :: application-local.yml / node_modules / target 이 목록에 없는지 확인
git commit -m "초기: 탈때야 v3 웹 버전 (2026-11-13 기준)"
gh repo create tdy3 --private --source=. --remote=origin --push
```
GitHub 웹에서 팀원을 Collaborator 로 초대하고, Settings → Branches 에서 `main` 보호 규칙(PR 필수)을 켠다. 팀원은 `docs/협업가이드.md` 1절대로 받는다.
키(`application-local.yml`)는 메신저로 따로 전달한다 — 저장소에는 `application-local.yml.example` 만 있다.
지금 버전에 들어 있는 기능과 남은 일은 `docs/CHANGELOG.md`.
