-- =====================================================================
-- V9: 로그인 세션 저장소 (Spring Session JDBC) + 접속기록 이벤트에서 토큰 재사용 제거 (T11-01, 2026-12-16 승인)
--
-- 배경: 사용자 2~3명·PC 1대 운영이라 JWT(Access/Refresh 토큰) + Redis 세션 구조를 걷어내고
--       Spring Security 표준 세션 로그인으로 바꾼다. 세션은 이미 쓰는 PostgreSQL 에 저장한다 (Redis 설치 불필요).
-- 테이블 명세·DDL 문서: docs/tables/spring_session.md, docs/tables/spring_session_attributes.md
-- 설계: docs/02-architecture.md 4장, 기능: docs/menus/M01-auth.md
-- 원칙
--   - 테이블 구조는 Spring Session JDBC 공식 PostgreSQL 스키마(schema-postgresql.sql)와 같다.
--     라이브러리가 이 이름·컬럼으로 SQL 을 실행하므로 이름·타입을 바꾸지 않는다 (앱 설정 initialize-schema: never — 스키마는 Flyway 만 만든다)
--   - 세션 ID 는 원문으로 저장된다 (Spring Session 기본 동작 — 2026-12-16 사용자 승인: DB 는 127.0.0.1 에서만 접속, 앱 계정만 사용)
--   - 세션 속성(로그인 사용자·보안 컨텍스트)에 비밀번호·해시는 넣지 않는다 (LoginUser 에 없음)
--   - 만료된 세션은 앱이 1분마다 지운다 (spring.session.jdbc.cleanup-cron 기본값) — 앱 계정에 DELETE 권한이 필요하다
-- 실행 계정: mirae_owner (Flyway). 앱 계정(${appUser})의 DML 권한은 V1 의 ALTER DEFAULT PRIVILEGES 로 자동 부여된다.
-- =====================================================================


-- ---------------------------------------------------------------------
-- 1) spring_session — 로그인 세션 1건 (세션 ID·만료 시각·사용자 검색용 이름)
-- ---------------------------------------------------------------------
CREATE TABLE spring_session (
    primary_id            CHAR(36)     NOT NULL,
    session_id            CHAR(36)     NOT NULL,
    creation_time         BIGINT       NOT NULL,
    last_access_time      BIGINT       NOT NULL,
    max_inactive_interval INT          NOT NULL,
    expiry_time           BIGINT       NOT NULL,
    principal_name        VARCHAR(100),
    CONSTRAINT spring_session_pk PRIMARY KEY (primary_id)
);

-- 쿠키의 세션 ID 로 찾기 (매 요청)
CREATE UNIQUE INDEX spring_session_ix1 ON spring_session (session_id);
-- 만료 세션 정리 (1분마다)
CREATE INDEX spring_session_ix2 ON spring_session (expiry_time);
-- 사용자별 세션 찾기 — 동시 로그인 한도, 역할 변경·비밀번호 초기화 시 강제 종료 (principal_name = 사용자 ID)
CREATE INDEX spring_session_ix3 ON spring_session (principal_name);

COMMENT ON TABLE spring_session IS '로그인 세션 (Spring Session JDBC). 유휴 30분 만료, 로그인 후 12시간 절대 만료(앱 필터), 만료 행은 앱이 1분마다 삭제';
COMMENT ON COLUMN spring_session.primary_id IS '내부 식별자 (UUID, 세션 ID 가 바뀌어도 유지)';
COMMENT ON COLUMN spring_session.session_id IS '세션 ID (UUID) — 쿠키 MIRAE_SID 로 전달. 로그인 성공 시 새로 발급 (세션 고정 방지)';
COMMENT ON COLUMN spring_session.creation_time IS '세션 생성 시각 (epoch ms) — 로그인 시각, 절대 만료 12시간 기준';
COMMENT ON COLUMN spring_session.last_access_time IS '마지막 요청 시각 (epoch ms)';
COMMENT ON COLUMN spring_session.max_inactive_interval IS '유휴 만료 (초, 1800 = 30분)';
COMMENT ON COLUMN spring_session.expiry_time IS '만료 예정 시각 (epoch ms) = 마지막 요청 + 유휴 만료';
COMMENT ON COLUMN spring_session.principal_name IS '사용자 검색용 이름 — 사용자 ID(app_user.user_id) 문자열. 로그인 전 세션은 없음(앱이 로그인 때만 세션을 만든다)';


-- ---------------------------------------------------------------------
-- 2) spring_session_attributes — 세션 속성 (보안 컨텍스트 = 로그인 사용자 정보, 직렬화)
-- ---------------------------------------------------------------------
CREATE TABLE spring_session_attributes (
    session_primary_id CHAR(36)     NOT NULL,
    attribute_name     VARCHAR(200) NOT NULL,
    attribute_bytes    BYTEA        NOT NULL,
    CONSTRAINT spring_session_attributes_pk PRIMARY KEY (session_primary_id, attribute_name),
    -- 세션이 지워지면(로그아웃·만료·강제 종료) 속성도 함께 지운다
    CONSTRAINT spring_session_attributes_fk FOREIGN KEY (session_primary_id) REFERENCES spring_session (primary_id) ON DELETE CASCADE
);

COMMENT ON TABLE spring_session_attributes IS '로그인 세션 속성 (Spring Session JDBC) — 보안 컨텍스트(LoginUser: 사용자 ID·이름·역할·비밀번호 변경 필요 여부). 비밀번호·해시 없음';
COMMENT ON COLUMN spring_session_attributes.session_primary_id IS '세션 내부 식별자 (FK → spring_session.primary_id)';
COMMENT ON COLUMN spring_session_attributes.attribute_name IS '속성 이름 (예: SPRING_SECURITY_CONTEXT)';
COMMENT ON COLUMN spring_session_attributes.attribute_bytes IS '속성 값 (Java 직렬화)';


-- ---------------------------------------------------------------------
-- 3) login_history — 이벤트에서 TOKEN_REUSE(Refresh Token 재사용 탐지) 제거
--    재발급 토큰이 없어져 더 이상 생기지 않는다. 운영 데이터가 없어 기록을 남길 필요가 없다 (2026-12-16 사용자 승인).
--    제약을 바꾸는 동안 기존 행도 다시 검사된다 — 개발 DB 에 TOKEN_REUSE 기록이 있으면 여기서 멈춘다
--    (그 PC 의 개발 DB 폴더 ~/.mirae/dev-pgdata 를 지우고 다시 실행 — docs/10-dev-environment.md 6장)
-- ---------------------------------------------------------------------
ALTER TABLE login_history DROP CONSTRAINT ck_login_history_event_type;
ALTER TABLE login_history ADD CONSTRAINT ck_login_history_event_type
    CHECK (event_type IN ('LOGIN_SUCCESS', 'LOGIN_FAIL', 'ACCOUNT_LOCKED', 'LOGOUT'));

COMMENT ON COLUMN login_history.event_type IS '이벤트: LOGIN_SUCCESS, LOGIN_FAIL, ACCOUNT_LOCKED, LOGOUT';
