@echo off
REM ============================================================
REM  TDY 공통 환경 설정 - setup.bat / start.bat 이 call 로 불러 쓴다
REM   - JAVA_HOME 을 못 찾으면 java 가 알려 주는 java.home 으로 채운다 (Maven 이 JAVA_HOME 을 요구)
REM   - Maven 은 PATH 의 mvn → 없으면 tools\maven (setup.bat 이 내려받음)
REM   - 파일은 UTF-8 로 읽고, 콘솔 출력은 Windows 콘솔 인코딩(MS949)을 그대로 따른다 (chcp 65001 을 쓰지 않음)
REM  반환: 환경변수 TDY_ROOT, MVN, JAVA_HOME, TDY_ENV_OK(1/0), TDY_ENV_MSG
REM ============================================================
set "TDY_ROOT=%~dp0..\.."
for %%i in ("%TDY_ROOT%") do set "TDY_ROOT=%%~fi"
set "TDY_ENV_OK=1"
set "TDY_ENV_MSG="

REM ---- Java ----
java -version >nul 2>&1
if errorlevel 1 (
  set "TDY_ENV_OK=0"
  set "TDY_ENV_MSG=Java 가 없습니다. setup.bat 을 먼저 실행하세요."
  goto :eof
)
set "JH="
for /f "tokens=1,* delims==" %%a in ('java -XshowSettings:properties -version 2^>^&1 ^| findstr /C:"java.home"') do set "JH=%%b"
if defined JH set "JH=%JH:~1%"
REM JAVA_HOME 이 비었거나 다른 JDK 를 가리키면 지금 PATH 의 java 로 맞춘다
if defined JH set "JAVA_HOME=%JH%"

REM ---- Maven ----
set "MVN="
where mvn >nul 2>&1 && set "MVN=mvn"
if not defined MVN if exist "%TDY_ROOT%\tools\maven\bin\mvn.cmd" set "MVN=%TDY_ROOT%\tools\maven\bin\mvn.cmd"

REM ---- 인코딩 ----
set "MAVEN_OPTS=-Dfile.encoding=UTF-8"
REM Java 18 이상은 file.encoding 기본값이 UTF-8 이라 JAVA_TOOL_OPTIONS 를 따로 주지 않는다 (예전에 남은 값도 지움)
set "JAVA_TOOL_OPTIONS="
goto :eof
