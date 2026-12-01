-- =====================================================================
-- V1: mirae 스키마 권한 설정 (T00-04, 2026-12-01 승인)
--
-- 실행 계정: mirae_owner (spring.flyway.user) — 스키마 소유자, 마이그레이션 전용
-- 실행 시점: 앱 기동 시 Flyway 가 자동 실행 (이미 적용된 버전은 다시 실행하지 않음)
--
-- ※ mirae 스키마 자체는 이 파일이 아니라 Flyway 가 만든다. (spring.flyway.schemas=mirae)
--   Flyway 는 이 파일을 실행하기 "전에" 이력 테이블(flyway_schema_history)을 mirae 스키마에 만들어야 하므로,
--   스키마가 없으면 먼저 mirae_owner 소유로 생성한다.
--
-- 목적: 앱 실행 계정(${appUser} = mirae_app)은 데이터 조회·변경(DML)만 하고,
--       테이블 생성·변경·삭제(DDL)는 할 수 없게 한다. (ISMS O-3 최소 권한, docs/08-table-spec.md 0.5)
--       → 앱이 SQL Injection 등으로 탈취되어도 테이블 구조를 바꾸거나 지울 수 없다.
-- =====================================================================

-- 1) 앱 계정이 mirae 스키마 안의 객체에 접근할 수 있게 한다. (USAGE = 들어갈 수 있는 권한, CREATE 는 주지 않음)
GRANT USAGE ON SCHEMA mirae TO ${appUser};

-- 2) 앞으로 mirae_owner 가 이 스키마에 만드는 "모든 테이블"에 앱 계정의 DML 권한을 자동 부여한다.
--    → V2 이후 마이그레이션마다 GRANT 를 빠뜨리는 실수를 막는다.
--    ※ 로그 테이블(login_history, audit_log)은 해당 마이그레이션에서 UPDATE, DELETE 를 REVOKE 한다. (변조 방지, ISMS L-3)
ALTER DEFAULT PRIVILEGES IN SCHEMA mirae
    GRANT SELECT, INSERT, UPDATE, DELETE ON TABLES TO ${appUser};

-- 3) 앞으로 만드는 시퀀스(식별자 자동 증가)도 사용할 수 있게 한다.
ALTER DEFAULT PRIVILEGES IN SCHEMA mirae
    GRANT USAGE, SELECT ON SEQUENCES TO ${appUser};

-- 4) public 스키마의 기본 권한을 모두 회수한다.
--    → 앱 계정이 우회 경로(public 스키마)로 테이블을 만들거나 객체를 심을 수 없게 한다.
--    (PostgreSQL 15+ 는 기본적으로 CREATE 를 주지 않지만, 점검 증적을 위해 명시한다)
REVOKE ALL ON SCHEMA public FROM PUBLIC;
