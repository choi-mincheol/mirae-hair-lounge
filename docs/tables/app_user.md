# app_user — 사용자

## 개요
| 항목 | 내용 |
|---|---|
| 한글명 | 사용자 (로그인 계정) |
| 스키마 | `mirae` |
| 마이그레이션 | `V2__create_app_user_and_login_history.sql` (T01-01, 2026-12-01) |
| 관련 기능 | F-AUTH (로그인·잠금·비밀번호 변경), F-USER (사용자 관리) |
| Java | `domain/user/domain/AppUser` (record), `UserRole`, `UserStatus` / Mapper `domain/user/mapper/UserMapper` |
| 삭제 정책 | **물리 삭제 없음** — `status = 'DISABLED'` 로 비활성화 (ISMS A-12) |
| 민감 정보 | `password_hash` 🔒 — 응답·로그 출력 금지 (`AppUser.toString()` 에서 가림) |

## 컬럼 명세
| # | 컬럼 | 타입 | NULL | 기본값 | 설명 |
|---|---|---|:-:|---|---|
| 1 | `user_id` | BIGINT | N | IDENTITY (ALWAYS) | 사용자 ID (PK) |
| 2 | `login_id` | VARCHAR(20) | N | | 로그인 아이디 — 영문 소문자·숫자 4~20자, 유일 |
| 3 | `password_hash` 🔒 | VARCHAR(100) | N | | BCrypt 해시 `{bcrypt}$2a$12$...` (68자) |
| 4 | `user_name` | VARCHAR(50) | N | | 사용자 이름 |
| 5 | `role` | VARCHAR(20) | N | | 역할: `ADMIN`, `USER` |
| 6 | `status` | VARCHAR(20) | N | `'ACTIVE'` | 상태: `ACTIVE`, `LOCKED`, `DISABLED` |
| 7 | `failed_login_count` | INTEGER | N | `0` | 연속 로그인 실패 횟수 (성공 시 0) |
| 8 | `locked_until` | TIMESTAMPTZ | Y | | 잠금 해제 예정 시각 (5회 실패 시 now()+30분) |
| 9 | `must_change_password` | BOOLEAN | N | `TRUE` | 다음 로그인 시 비밀번호 변경 강제 |
| 10 | `password_changed_at` | TIMESTAMPTZ | Y | | 최근 비밀번호 변경 시각 (90일 경과 안내 기준) |
| 11 | `last_login_at` | TIMESTAMPTZ | Y | | 최근 로그인 성공 시각 (90일 미접속 경고 기준) |
| 12 | `created_at` | TIMESTAMPTZ | N | `now()` | 등록 일시 |
| 13 | `created_by` | BIGINT | Y | | 등록자 user_id (시스템 생성 시 NULL, FK 없음) |
| 14 | `updated_at` | TIMESTAMPTZ | N | `now()` | 수정 일시 (앱에서 갱신) |
| 15 | `updated_by` | BIGINT | Y | | 수정자 user_id (FK 없음) |

## 제약조건
| 이름 | 종류 | 내용 |
|---|---|---|
| `pk_app_user` | PK | `user_id` |
| `uk_app_user_login_id` | UNIQUE | `login_id` — 중복 시 `DuplicateKeyException` → 409 |
| `ck_app_user_login_id` | CHECK | `login_id ~ '^[a-z0-9]{4,20}$'` (대문자 금지 → 'Admin'/'admin' 혼동 방지) |
| `ck_app_user_role` | CHECK | `role IN ('ADMIN', 'USER')` |
| `ck_app_user_status` | CHECK | `status IN ('ACTIVE', 'LOCKED', 'DISABLED')` |
| `ck_app_user_failed_login_count` | CHECK | `failed_login_count >= 0` |

## 인덱스
| 이름 | 컬럼 | 용도 |
|---|---|---|
| `pk_app_user` | (`user_id`) | PK |
| `uk_app_user_login_id` | (`login_id`) | 로그인 조회, 중복 방지 |
| `idx_app_user_status` | (`status`) | 잠김·비활성 계정 조회 |

## 권한
| 계정 | 권한 |
|---|---|
| `mirae_owner` | 소유자 (DDL) |
| `mirae_app` | SELECT, INSERT, UPDATE, DELETE (V1 기본 권한) |

## DDL
```sql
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
```

## 변경 이력
| 일자 | 마이그레이션 | Task | 내용 |
|---|---|---|---|
| 2026-12-01 | V2 | T01-01 | 최초 생성 |
