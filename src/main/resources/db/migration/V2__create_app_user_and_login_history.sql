-- =====================================================================
-- V2: 사용자 · 비밀번호 이력 · 접속기록 테이블 (T01-01, 2026-12-01 승인)
--
-- 설계: docs/08-table-spec.md 1~3장, 테이블 명세·DDL 문서: docs/tables/{app_user, password_history, login_history}.md
-- 실행 계정: mirae_owner (Flyway). 앱 계정(${appUser})의 DML 권한은 V1 의 ALTER DEFAULT PRIVILEGES 로 자동 부여된다.
-- 규칙: 식별자 IDENTITY, 일시 TIMESTAMPTZ(UTC 저장), 코드값 VARCHAR + CHECK (Java enum 이름과 동일)
-- =====================================================================


-- ---------------------------------------------------------------------
-- 1) app_user — 로그인 계정 (물리 삭제하지 않고 status=DISABLED 로 비활성화)
-- ---------------------------------------------------------------------
CREATE TABLE app_user (
    user_id              BIGINT       GENERATED ALWAYS AS IDENTITY,
    login_id             VARCHAR(20)  NOT NULL,
    password_hash        VARCHAR(100) NOT NULL,
    user_name            VARCHAR(50)  NOT NULL,
    role                 VARCHAR(20)  NOT NULL,
    status               VARCHAR(20)  NOT NULL DEFAULT 'ACTIVE',
    failed_login_count   INTEGER      NOT NULL DEFAULT 0,
    locked_until         TIMESTAMPTZ,
    must_change_password BOOLEAN      NOT NULL DEFAULT TRUE,
    password_changed_at  TIMESTAMPTZ,
    last_login_at        TIMESTAMPTZ,
    created_at           TIMESTAMPTZ  NOT NULL DEFAULT now(),
    created_by           BIGINT,
    updated_at           TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_by           BIGINT,
    CONSTRAINT pk_app_user PRIMARY KEY (user_id),
    CONSTRAINT uk_app_user_login_id UNIQUE (login_id),
    -- 아이디: 영문 소문자·숫자 4~20자 (대문자를 막아 'Admin'/'admin' 같은 혼동 계정 방지)
    CONSTRAINT ck_app_user_login_id CHECK (login_id ~ '^[a-z0-9]{4,20}$'),
    CONSTRAINT ck_app_user_role CHECK (role IN ('ADMIN', 'USER')),
    CONSTRAINT ck_app_user_status CHECK (status IN ('ACTIVE', 'LOCKED', 'DISABLED')),
    CONSTRAINT ck_app_user_failed_login_count CHECK (failed_login_count >= 0)
);

CREATE INDEX idx_app_user_status ON app_user (status);

COMMENT ON TABLE app_user IS '사용자 (로그인 계정). 물리 삭제 없이 status=DISABLED 로 비활성화';
COMMENT ON COLUMN app_user.user_id IS '사용자 ID';
COMMENT ON COLUMN app_user.login_id IS '로그인 아이디 (영문 소문자·숫자 4~20자, 유일)';
COMMENT ON COLUMN app_user.password_hash IS 'BCrypt 해시 ({bcrypt}$2a$12$...). 응답·로그 출력 금지';
COMMENT ON COLUMN app_user.user_name IS '사용자 이름';
COMMENT ON COLUMN app_user.role IS '역할: ADMIN, USER';
COMMENT ON COLUMN app_user.status IS '계정 상태: ACTIVE, LOCKED, DISABLED';
COMMENT ON COLUMN app_user.failed_login_count IS '연속 로그인 실패 횟수 (성공 시 0)';
COMMENT ON COLUMN app_user.locked_until IS '잠금 해제 예정 시각 (5회 실패 시 now()+30분)';
COMMENT ON COLUMN app_user.must_change_password IS '다음 로그인 시 비밀번호 변경 강제 여부';
COMMENT ON COLUMN app_user.password_changed_at IS '최근 비밀번호 변경 시각 (90일 경과 안내 기준)';
COMMENT ON COLUMN app_user.last_login_at IS '최근 로그인 성공 시각 (90일 미접속 경고 기준)';
COMMENT ON COLUMN app_user.created_at IS '등록 일시';
COMMENT ON COLUMN app_user.created_by IS '등록자 user_id (시스템 생성 시 NULL)';
COMMENT ON COLUMN app_user.updated_at IS '수정 일시 (앱에서 갱신)';
COMMENT ON COLUMN app_user.updated_by IS '수정자 user_id';


-- ---------------------------------------------------------------------
-- 2) password_history — 비밀번호 이력 (직전 비밀번호 재사용 금지, ISMS A-7)
--    사용자당 최근 2개만 유지 (오래된 행은 비밀번호 변경 시 앱이 삭제 — T01-06)
-- ---------------------------------------------------------------------
CREATE TABLE password_history (
    history_id    BIGINT       GENERATED ALWAYS AS IDENTITY,
    user_id       BIGINT       NOT NULL,
    password_hash VARCHAR(100) NOT NULL,
    created_at    TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CONSTRAINT pk_password_history PRIMARY KEY (history_id),
    -- 사용자는 물리 삭제하지 않으므로 CASCADE 없이 기본(RESTRICT) 동작
    CONSTRAINT fk_password_history_user FOREIGN KEY (user_id) REFERENCES app_user (user_id)
);

CREATE INDEX idx_password_history_user ON password_history (user_id, created_at DESC);

COMMENT ON TABLE password_history IS '비밀번호 이력 (직전 비밀번호 재사용 금지용, 사용자당 최근 2개 유지)';
COMMENT ON COLUMN password_history.history_id IS '이력 ID';
COMMENT ON COLUMN password_history.user_id IS '사용자 ID';
COMMENT ON COLUMN password_history.password_hash IS '과거 비밀번호 BCrypt 해시. 응답·로그 출력 금지';
COMMENT ON COLUMN password_history.created_at IS '해당 비밀번호 사용 시작 시각';


-- ---------------------------------------------------------------------
-- 3) login_history — 접속기록 (로그 테이블, ISMS 2.9.4 · 1년 이상 보관)
--    user_id 는 FK 없음: 없는 아이디로 시도한 기록(user_id NULL)도 남겨야 하고, 로그는 사용자 상태와 무관하게 보존한다
-- ---------------------------------------------------------------------
CREATE TABLE login_history (
    history_id  BIGINT       GENERATED ALWAYS AS IDENTITY,
    user_id     BIGINT,
    login_id    VARCHAR(50)  NOT NULL,
    event_type  VARCHAR(20)  NOT NULL,
    fail_reason VARCHAR(30),
    client_ip   VARCHAR(45)  NOT NULL,
    user_agent  VARCHAR(300),
    created_at  TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CONSTRAINT pk_login_history PRIMARY KEY (history_id),
    CONSTRAINT ck_login_history_event_type
        CHECK (event_type IN ('LOGIN_SUCCESS', 'LOGIN_FAIL', 'ACCOUNT_LOCKED', 'LOGOUT', 'TOKEN_REUSE')),
    CONSTRAINT ck_login_history_fail_reason
        CHECK (fail_reason IS NULL OR fail_reason IN ('BAD_CREDENTIALS', 'LOCKED', 'DISABLED', 'RATE_LIMITED'))
);

CREATE INDEX idx_login_history_created ON login_history (created_at);
CREATE INDEX idx_login_history_user ON login_history (user_id, created_at DESC);

COMMENT ON TABLE login_history IS '접속기록 (로그). 1년 이상 보관, 앱 계정은 조회·등록만 가능';
COMMENT ON COLUMN login_history.history_id IS '기록 ID';
COMMENT ON COLUMN login_history.user_id IS '사용자 ID (없는 아이디로 시도 시 NULL, FK 없음)';
COMMENT ON COLUMN login_history.login_id IS '입력된 아이디 (50자 초과분 절삭, 조회 화면에서 마스킹)';
COMMENT ON COLUMN login_history.event_type IS '이벤트: LOGIN_SUCCESS, LOGIN_FAIL, ACCOUNT_LOCKED, LOGOUT, TOKEN_REUSE';
COMMENT ON COLUMN login_history.fail_reason IS '실패 사유 (내부 분석용, 화면 응답 미노출): BAD_CREDENTIALS, LOCKED, DISABLED, RATE_LIMITED';
COMMENT ON COLUMN login_history.client_ip IS '접속 IP (IPv6 최대 45자)';
COMMENT ON COLUMN login_history.user_agent IS '브라우저 정보 (300자 절삭)';
COMMENT ON COLUMN login_history.created_at IS '발생 일시';

-- 로그 위변조 방지 (ISMS L-3): 앱 계정은 접속기록을 수정·삭제할 수 없다 (조회·등록만)
-- V1 의 기본 권한으로 받은 UPDATE, DELETE 를 회수한다. 보관기간 경과분 정리는 mirae_owner 권한의 운영 스크립트로 한다
REVOKE UPDATE, DELETE ON login_history FROM ${appUser};
