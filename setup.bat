@echo off
REM 이 파일은 한글 Windows 기본 인코딩(CP949, ANSI)으로 저장되어 있습니다. UTF-8 로 바꿔 저장하지 마세요.
REM 더블클릭으로 실행해도 오류 메시지가 남도록 자기 자신을 cmd /k 창에서 다시 실행한다 (괄호 블록 없이 - 경로에 괄호가 있어도 안전)
if defined TDY_SETUP_WRAPPED goto :wrapped
set "TDY_SETUP_WRAPPED=1"
cmd /k call "%~f0"
exit /b
:wrapped
setlocal EnableDelayedExpansion
title TDY 처음 설정
cd /d "%~dp0"

echo.
echo  =====================================================
echo    탈때야(TDY) 처음 설정  -  이 PC 에서 한 번만 실행
echo  =====================================================
echo.
echo   확인·설치 순서: 경로 → Java 21 → Node.js → Maven → PostgreSQL(DB) → 키 파일 → 라이브러리
echo   (설치가 필요한 것은 묻고 나서 진행합니다. 인터넷이 필요합니다)
echo.

REM ---------- 0. 경로 검사 ----------
set "P=%~dp0"
powershell -NoProfile -Command "if ('%P:'=''%' -match '[^\x20-\x7E]') { exit 1 } else { exit 0 }"
if errorlevel 1 (
  echo  [경고] 프로젝트 경로에 한글이 있습니다:  !P!
  echo         Java 빌드가 가끔 이상하게 동작합니다. C:\dev\tdy3 처럼 영문 경로로 옮기는 것을 권합니다.
  echo.
)
if not "%P%"=="%P: =%" (
  echo  [경고] 프로젝트 경로에 공백이 있습니다. 문제가 생기면 C:\dev\tdy3 로 옮기세요.
  echo.
)

REM ---------- 1. Java 21 ----------
echo  [1/6] Java 확인
java -version >nul 2>&1
if errorlevel 1 goto :no_java
java -version 2>&1 | findstr /C:"version \"21" >nul
if errorlevel 1 (
  echo        Java 는 있지만 21 이 아닙니다:
  java -version 2>&1 | findstr /C:"version"
  echo        그대로 진행해 보되, 빌드 오류가 나면 JDK 21 을 설치하세요.
) else (
  echo        OK - Java 21
)
goto :java_done
:no_java
echo        Java 가 없습니다.
call :ask "JDK 21 (Temurin) 을 winget 으로 지금 설치할까요?"
if "!ANS!"=="Y" (
  winget install -e --id EclipseAdoptium.Temurin.21.JDK --accept-package-agreements --accept-source-agreements
  echo.
  echo        설치했습니다. 새 PATH 를 적용하려면 이 창을 닫고 setup.bat 을 다시 실행하세요.
  pause
  exit /b 1
) else (
  echo        https://adoptium.net 에서 JDK 21 을 설치한 뒤 다시 실행하세요.
  pause
  exit /b 1
)
:java_done

REM ---------- 2. Node.js ----------
echo  [2/6] Node.js 확인
node -v >nul 2>&1
if errorlevel 1 goto :no_node
for /f "tokens=1 delims=v." %%a in ('node -v') do set NODE_MAJOR=%%a
if !NODE_MAJOR! LSS 20 (
  echo        Node.js 가 너무 오래됐습니다:
  node -v
  echo        20 이상이 필요합니다. https://nodejs.org 에서 LTS 를 설치하세요.
) else (
  for /f %%v in ('node -v') do echo        OK - Node.js %%v
)
goto :node_done
:no_node
echo        Node.js 가 없습니다.
call :ask "Node.js LTS 를 winget 으로 지금 설치할까요?"
if "!ANS!"=="Y" (
  winget install -e --id OpenJS.NodeJS.LTS --accept-package-agreements --accept-source-agreements
  echo.
  echo        설치했습니다. 새 PATH 를 적용하려면 이 창을 닫고 setup.bat 을 다시 실행하세요.
  pause
  exit /b 1
) else (
  echo        https://nodejs.org 에서 LTS 를 설치한 뒤 다시 실행하세요.
  pause
  exit /b 1
)
:node_done

REM ---------- 3. Maven ----------
echo  [3/6] Maven 확인
call "%~dp0tools\windows\env.bat"
if defined MVN (
  echo        OK - !MVN!
) else (
  echo        Maven 이 없어 프로젝트 안 tools\maven 에 내려받습니다. 약 10MB, 1~2분 걸립니다.
  set "MVN_VER=3.9.9"
  set "MVN_URL=https://archive.apache.org/dist/maven/maven-3/!MVN_VER!/binaries/apache-maven-!MVN_VER!-bin.zip"
  powershell -NoProfile -ExecutionPolicy Bypass -Command "$ProgressPreference='SilentlyContinue'; $z=Join-Path $env:TEMP 'tdy-maven.zip'; Invoke-WebRequest -Uri '!MVN_URL!' -OutFile $z; $t=Join-Path $env:TEMP 'tdy-maven'; if (Test-Path $t) { Remove-Item $t -Recurse -Force }; Expand-Archive -Path $z -DestinationPath $t -Force; $d=Get-ChildItem $t -Directory | Select-Object -First 1; New-Item -ItemType Directory -Force -Path 'tools' | Out-Null; if (Test-Path 'tools\maven') { Remove-Item 'tools\maven' -Recurse -Force }; Move-Item $d.FullName 'tools\maven'; Remove-Item $z -Force"
  if exist "tools\maven\bin\mvn.cmd" (
    set "MVN=%~dp0tools\maven\bin\mvn.cmd"
    echo        OK - tools\maven 에 설치
  ) else (
    echo        [실패] Maven 을 내려받지 못했습니다. 인터넷을 확인하거나 https://maven.apache.org 에서 설치 후 PATH 에 넣으세요.
    pause
    exit /b 1
  )
)

REM ---------- 4. PostgreSQL ----------
echo  [4/6] 데이터베이스 (PostgreSQL)
set "PSQL="
where psql >nul 2>&1 && set "PSQL=psql"
if not defined PSQL for /d %%d in ("%ProgramFiles%\PostgreSQL\*") do if exist "%%d\bin\psql.exe" set "PSQL=%%d\bin\psql.exe"
if defined PSQL goto :db_psql
where docker >nul 2>&1
if not errorlevel 1 goto :db_docker
echo        PostgreSQL 도 Docker 도 없습니다.
call :ask "PostgreSQL 16 을 winget 으로 지금 설치할까요? (설치 중 postgres 비밀번호를 정하게 됩니다)"
if "!ANS!"=="Y" (
  winget install -e --id PostgreSQL.PostgreSQL.16 --accept-package-agreements --accept-source-agreements
  echo.
  echo        설치했습니다. 이 창을 닫고 setup.bat 을 다시 실행하면 DB 를 만듭니다.
  pause
  exit /b 1
)
echo        나중에 직접 만들려면: 실행방법.txt 의 1장
goto :db_done

:db_psql
echo        PostgreSQL 발견 - 사용자 tdy / DB tdy3 를 만듭니다 (이미 있으면 건너뜀)
set "PGADMIN=postgres"
set /p PGADMIN="        PostgreSQL 관리자 계정 이름 [postgres]: "
echo        아래에서 !PGADMIN! 계정의 비밀번호를 입력하세요 (설치할 때 정한 것, 입력해도 안 보임)
set "PGCLIENTENCODING=UTF8"
"!PSQL!" -h localhost -U !PGADMIN! -d postgres -v ON_ERROR_STOP=0 -f "%~dp0tools\windows\setup_db.sql"
if errorlevel 1 (
  echo        [경고] DB 만들기에 실패했습니다. 비밀번호가 틀렸거나 서비스가 꺼져 있을 수 있습니다.
  echo               나중에 다시 setup.bat 을 실행하거나 실행방법.txt 1장대로 직접 만드세요.
) else (
  echo        OK - DB 준비됨
)
goto :db_done

:db_docker
echo        PostgreSQL 은 없고 Docker 가 있습니다 - Docker 로 DB 를 띄웁니다 (backend\docker-compose.yml)
pushd backend
docker compose up -d
popd
echo        OK - 컨테이너 tdy3-postgres (사용자 tdy / DB tdy3 자동 생성)
:db_done

REM ---------- 5. 키 파일 ----------
echo  [5/6] 키 파일 (backend\application-local.yml)
if exist "backend\application-local.yml" (
  echo        이미 있습니다 - 그대로 둡니다
) else (
  copy /y "backend\application-local.yml.example" "backend\application-local.yml" >nul
  echo        예시 파일을 복사했습니다. 키를 넣지 않으면 시연 MOCK 모드로 돌아갑니다.
  echo        지도 TMAP · 경로 카카오 · 실시간 버스 · 돌발정보 TOPIS 를 쓰려면 이 파일에 키를 채우세요.
  call :ask "지금 메모장으로 열어서 키를 채울까요?"
  if "!ANS!"=="Y" start "" notepad "backend\application-local.yml"
)
if not exist "frontend\.env" copy /y "frontend\.env.example" "frontend\.env" >nul

REM ---------- 6. 라이브러리 ----------
echo  [6/6] 라이브러리 내려받기 (처음엔 3~10분)
echo        - 프론트엔드 (npm install)
pushd frontend
call npm.cmd install --no-audit --no-fund
if errorlevel 1 (
  popd
  echo        [실패] npm install 오류. 위 메시지를 확인하세요.
  pause
  exit /b 1
)
popd
echo        - 백엔드 (Maven 의존성 + 컴파일)
pushd backend
call "!MVN!" -q -B -DskipTests compile
if errorlevel 1 (
  popd
  echo        [실패] 백엔드 빌드 오류. 위 메시지를 확인하세요. Java 21 인지, 인터넷이 되는지 보세요.
  pause
  exit /b 1
)
popd

echo.
echo  =====================================================
echo    설정 끝.  이제 start.bat 으로 실행하면 됩니다.
echo    데모 계정: demo / demo1234!
echo  =====================================================
echo.
pause
exit /b 0

:ask
REM 사용법: call :ask "질문"  → ANS 가 Y 또는 N
choice /C YN /N /M "%~1 [Y/N] "
if errorlevel 2 (set "ANS=N") else (set "ANS=Y")
goto :eof
