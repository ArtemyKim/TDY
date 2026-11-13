@echo off
REM 이 파일은 한글 Windows 기본 인코딩(CP949, ANSI)으로 저장되어 있습니다. UTF-8 로 바꿔 저장하지 마세요.
setlocal EnableDelayedExpansion
title TDY 실행
cd /d "%~dp0"

call "%~dp0tools\windows\env.bat"
if "%TDY_ENV_OK%"=="0" (
  echo  %TDY_ENV_MSG%
  pause
  exit /b 1
)
if not defined MVN (
  echo  Maven 이 없습니다. setup.bat 을 먼저 실행하세요.
  pause
  exit /b 1
)
if not exist "frontend\node_modules" (
  echo  프론트엔드 라이브러리가 없습니다. setup.bat 을 먼저 실행하세요.
  pause
  exit /b 1
)
if not exist "backend\application-local.yml" (
  echo  [안내] backend\application-local.yml 이 없어 예시 파일을 복사합니다. 키가 없으니 시연 모드입니다.
  copy /y "backend\application-local.yml.example" "backend\application-local.yml" >nul
)

REM 백엔드는 spring-boot:run 대신 jar 로 빌드해 java -jar 로 띄운다.
REM -Dlogging.charset.console=MS949 : 서버 로그 한글을 cmd 창(MS949)에 맞춰 출력 (없으면 한글이 깨져 보임)
REM  (spring-boot:run 은 클래스패스를 인자 파일로 넘기는데, 경로에 한글이 있으면 인코딩이 어긋나 "기본 클래스 com.tdy.TdyApplication 을 찾을 수 없습니다" 오류가 난다)
REM ---- 이미 켜져 있는지 ----
netstat -ano | findstr /R /C:":8080 .*LISTENING" >nul && (
  echo  [안내] 8080 포트가 이미 사용 중입니다 - 백엔드가 켜져 있거나 다른 프로그램이 쓰고 있습니다.
  echo         끄려면 stop.bat
  set "SKIP_BE=1"
)
netstat -ano | findstr /R /C:":5173 .*LISTENING" >nul && (
  echo  [안내] 5173 포트가 이미 사용 중입니다 - 프론트엔드가 켜져 있습니다.
  set "SKIP_FE=1"
)

echo.
echo  =====================================================
echo    탈때야(TDY) 실행
echo  =====================================================
echo    백엔드  http://localhost:8080  (별도 창)
echo    프론트  http://localhost:5173  (별도 창)
echo    끄기    stop.bat  또는 각 창 닫기
echo.

if not defined SKIP_BE (
  echo  백엔드 창을 엽니다... 첫 실행은 마스터 데이터 적재로 1~2분 더 걸립니다.
  start "TDY 백엔드 - 닫으면 종료" /D "%~dp0backend" cmd /k ""!MVN!" -q -B -DskipTests package && java -Dlogging.charset.console=MS949 -jar target\tdy-backend-0.1.0.jar"
)
if not defined SKIP_FE (
  echo  프론트엔드 창을 엽니다...
  start "TDY 프론트엔드 - 닫으면 종료" /D "%~dp0frontend" cmd /k "npm.cmd run dev"
)

echo.
echo  백엔드가 준비될 때까지 기다립니다 (최대 5분)
set /a N=0
:wait
set /a N+=1
for /f %%c in ('curl -s -o nul -w "%%{http_code}" http://localhost:8080/api/health 2^>nul') do set "CODE=%%c"
if "!CODE!"=="200" goto :ready
if !N! GEQ 100 goto :timeout
<nul set /p "=."
timeout /t 3 /nobreak >nul
goto :wait

:ready
echo.
echo  백엔드 준비됨. 브라우저를 엽니다 → http://localhost:5173   (데모 계정 demo / demo1234!)
start "" "http://localhost:5173"
timeout /t 3 >nul
exit /b 0

:timeout
echo.
echo  [안내] 5분 안에 백엔드가 응답하지 않았습니다. "TDY 백엔드" 창의 메시지를 확인하세요.
echo         (DB 접속 실패, 포트 충돌, 첫 실행 라이브러리 다운로드 지연 등). 준비되면 브라우저에서 http://localhost:5173 을 여세요.
pause
exit /b 1
