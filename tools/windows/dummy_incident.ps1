# 점검용 더미 이례상황 넣기/지우기 (개발 DB 전용) — 이례상황 지연 표시("40분 + 2분")를 실제 집회가 없을 때도 확인하려고 쓴다
#   넣기 :  powershell -ExecutionPolicy Bypass -File tools\windows\dummy_incident.ps1
#   지우기:  powershell -ExecutionPolicy Bypass -File tools\windows\dummy_incident.ps1 -Remove
# DB 접속 정보는 application.yml 과 같은 규칙: 환경변수 DB_USER / DB_PASSWORD 가 있으면 그 값, 없으면 setup_db.sql 이 만든 개발용 기본 계정
param([switch]$Remove)

$psql = (Get-Command psql -ErrorAction SilentlyContinue).Source
if (-not $psql) {
  $found = Get-ChildItem "$env:ProgramFiles\PostgreSQL\*\bin\psql.exe" -ErrorAction SilentlyContinue | Sort-Object FullName | Select-Object -Last 1
  if ($found) { $psql = $found.FullName }
}
if (-not $psql) { Write-Host "psql 을 찾지 못했습니다 (PostgreSQL 설치 폴더의 bin)"; exit 1 }

$user = if ($env:DB_USER) { $env:DB_USER } else { 'tdy' }
$env:PGPASSWORD = if ($env:DB_PASSWORD) { $env:DB_PASSWORD } else { 'tdy1234' }
$env:PGCLIENTENCODING = 'UTF8'
$sql = if ($Remove) { 'dummy_incident_remove.sql' } else { 'dummy_incident_add.sql' }

& $psql -h localhost -U $user -d tdy3 -v ON_ERROR_STOP=1 -f (Join-Path $PSScriptRoot $sql)
if ($LASTEXITCODE -ne 0) { Write-Host "실패했습니다 (DB 가 켜져 있는지 확인)"; exit 1 }
if ($Remove) { Write-Host "더미 이례상황을 지웠습니다." }
else { Write-Host "더미 이례상황을 넣었습니다. 영향 노선은 서버가 계산하므로 서버를 다시 켜 주세요 (또는 매시 5분 재계산)." }
