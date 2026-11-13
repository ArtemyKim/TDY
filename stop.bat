@echo off
REM 이 파일은 한글 Windows 기본 인코딩(CP949, ANSI)으로 저장되어 있습니다. UTF-8 로 바꿔 저장하지 마세요.
setlocal EnableDelayedExpansion
title TDY 종료
echo  탈때야(TDY) 서버를 끕니다...
set "KILLED=0"
for %%P in (8080 5173) do (
  for /f "tokens=5" %%p in ('netstat -ano ^| findstr /R /C:":%%P .*LISTENING"') do (
    if not "%%p"=="0" (
      taskkill /PID %%p /T /F >nul 2>&1 && (
        echo   - 포트 %%P 프로세스 종료, PID %%p
        set "KILLED=1"
      )
    )
  )
)
REM 남은 콘솔 창 정리
taskkill /FI "WINDOWTITLE eq TDY 백엔드*" /T /F >nul 2>&1
taskkill /FI "WINDOWTITLE eq TDY 프론트엔드*" /T /F >nul 2>&1
if "!KILLED!"=="0" echo   켜져 있는 서버가 없습니다.
echo  끝.
timeout /t 2 >nul
exit /b 0
