-- TDY 개발 DB 만들기 (여러 번 실행해도 안전: 이미 있으면 건너뜀)
DO $$
BEGIN
  IF NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'tdy') THEN
    CREATE ROLE tdy LOGIN PASSWORD 'tdy1234';
    RAISE NOTICE '사용자 tdy 를 만들었습니다';
  ELSE
    RAISE NOTICE '사용자 tdy 는 이미 있습니다';
  END IF;
END
$$;
SELECT 'CREATE DATABASE tdy3 OWNER tdy' WHERE NOT EXISTS (SELECT 1 FROM pg_database WHERE datname = 'tdy3')\gexec
SELECT datname AS "DB", pg_catalog.pg_get_userbyid(datdba) AS "소유자" FROM pg_database WHERE datname = 'tdy3';
