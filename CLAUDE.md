# 탈때야(TDY) v3 — Claude Code 작업 지침

이 파일은 VS Code 의 Claude Code 가 저장소를 열 때 자동으로 읽는다. 사람이 읽어도 되게 썼다.
5명이 **같은 Claude 계정**을 쓰지만 **GitHub 계정과 PC 는 각자** 것이다. git 작업(브랜치·커밋·push·PR)은 이 PC 의 git 자격증명으로 실행된다.

## 1. 프로젝트 한 줄 요약
광역버스 잔여좌석 예측 + 출퇴근 루틴 알림 + 이례상황(집회·사고) 경고 PWA. 백엔드 Spring Boot, 프론트 Vue 3, DB PostgreSQL(`tdy3`), 지도 TMAP, 경로 탐색 카카오맵 REST.
자세한 구조·실행은 `README.md`, `실행방법.txt`. **코드를 고치기 전에 `docs/API.md`(API 계약)·`docs/DB.md`·`docs/DESIGN.md` 를 먼저 읽는다.**

## 2. 기술 스택 — 바꾸지 않는다
- 백엔드: Java 21, Spring Boot 3.3, Maven, **MyBatis XML 매퍼** (JPA·Lombok 금지), Flyway, PostgreSQL 16, Jsoup, web-push
- 프론트: Vue 3 `<script setup>` **순수 JS**(TypeScript 금지), Vite, Pinia, Vue Router, Axios, vite-plugin-pwa, TMAP JS SDK v2
- 모든 키·비밀번호는 `backend/application-local.yml` 한 파일 (git 제외, `application-local.yml.example` 참고). 프론트에 키를 두지 않는다
- 새 라이브러리를 추가하려면 먼저 사용자에게 이유와 대안을 말하고 승인받는다

## 3. 코드 규칙
- 주석·커밋 메시지·문서는 **한국어**. 클래스/메서드 머리에 "무엇을·왜" 한 줄 (요구사항 번호 FR-xx 있으면 함께)
- 작은 변경: 요청과 직접 관계없는 코드·주석·포맷은 건드리지 않는다. 내 변경으로 안 쓰게 된 import·변수만 정리
- 단순하게: 요청에 없는 기능·옵션·추상화를 만들지 않는다. 200줄이 50줄이 될 수 있으면 다시 쓴다
- 모르는 건 묻는다: 해석이 여럿이면 고르지 말고 제시한다. 추정으로 넣은 값(좌표·상수·URL)은 코드 주석과 답변에 "추정" 이라고 밝힌다
- API 모양을 바꾸면 **같은 커밋에서 `docs/API.md` 를 고친다**. DB 를 바꾸면 `docs/DB.md` 도
- DB 변경은 **새 Flyway 파일**(`V3__설명.sql`, `V4__…`)로만. 이미 push 된 `V1`, `V2` 는 절대 수정하지 않는다 (수정하면 팀원 DB 가 전부 깨진다)
- 프론트 화면 모양은 `docs/prototype.html` 기준. 토큰 색(`tokens.css`) 밖의 색을 새로 만들지 않는다

## 4. 검증 — 끝났다고 말하기 전에 반드시
- 백엔드: `cd backend && mvn -q compile` (테스트 있으면 `mvn -q test`)
- 프론트: `cd frontend && npm run build`
- 둘 중 하나라도 실패하면 고칠 때까지 "완료" 라고 하지 않는다. 실행이 필요한 변경(DB·외부 API)은 사용자에게 어떻게 확인할지 알려 준다
- 단위 테스트: `backend/src/test/java` (JUnit 5). 파서·계산 로직을 고치면 테스트도 같이 고친다

## 5. Git 작업 규칙 (Claude 가 git 명령을 대신 실행할 때)
- 시작: `git switch main && git pull --rebase` → `git switch -c feature/<짧은-영문-설명>` (예: `feature/incident-buffer`)
- **main 에 직접 커밋·push 금지.** 항상 feature 브랜치 → PR. `git push --force` 금지 (내 feature 브랜치에서도 묻고 한다)
- 커밋: 작은 단위, 메시지는 한국어 `유형: 내용` (`기능: 루틴 경로 지도 표시`, `수정: 카카오 403 처리`, `문서: API.md 루틴 절 갱신`, `리팩터:`, `테스트:`)
- 커밋 전에 `git status` 로 **`application-local.yml`·`node_modules`·`target` 이 안 들어가는지** 확인. 들어가 있으면 커밋하지 않고 알린다
- push 후 PR 은 `gh pr create` 로 만들고(템플릿 `.github/PULL_REQUEST_TEMPLATE.md`), 본문에 "무엇을·왜·어떻게 확인했는지" 를 쓴다. 리뷰어 1명 이상 승인 후 merge
- 충돌이 나면 임의로 한쪽을 버리지 말고 양쪽 변경 내용을 사용자에게 보여 주고 결정을 받는다
- 남의 브랜치는 건드리지 않는다. 같은 파일을 여럿이 고치는 일이 생기면 `docs/협업가이드.md` 의 담당 영역을 따른다

## 6. 절대 하지 않을 것
- `application-local.yml`, 키, 비밀번호를 커밋·출력·로그에 남기기
- `V1__init.sql`, `V2__seed.sql` 수정, `DROP DATABASE` 류를 사용자 확인 없이 실행
- 마스터 CSV(`backend/src/main/resources/db/data/*.csv`) 를 손으로 편집 (수집 도구 `tools/data-collector` 로만 생성)
- 외부 API 를 반복 호출하는 코드(쿼터: 카카오 대중교통·도보 각 일 1,000건, 공공데이터 키당 일 1,000건)를 테스트라며 루프로 돌리기

## 7. 자주 쓰는 위치
| 무엇 | 어디 |
| --- | --- |
| API 계약 | `docs/API.md` |
| DB 스키마 | `docs/DB.md`, `backend/src/main/resources/db/migration/` |
| 화면 규격 | `docs/DESIGN.md`, `docs/prototype.html` |
| 카카오 경로 파서·매칭 | `backend/.../infra/external/kakao/`, `domain/transit/service/LegMatcher.java` |
| 루틴 알람 규칙 | `domain/routine/service/RoutineTargetResolver.java` (README §루틴 알람 규칙 A′) |
| 이례상황 | `domain/incident/` (출처 어댑터 `IncidentSource`) |
| 프론트 화면 | `frontend/src/views/`, 지도 `components/map/`, 상태 `stores/` |
| 팀 협업 규칙 | `docs/협업가이드.md` |
| 변경 기록·남은 일 | `docs/CHANGELOG.md` (PR 머지 때 한 줄 추가) |
