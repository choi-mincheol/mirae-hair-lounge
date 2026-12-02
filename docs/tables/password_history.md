# password_history — 비밀번호 이력

## 개요
| 항목 | 내용 |
|---|---|
| 한글명 | 비밀번호 이력 |
| 스키마 | `mirae` |
| 마이그레이션 | `V2__create_app_user_and_login_history.sql` (T01-01, 2026-12-01) |
| 관련 기능 | F-AUTH-05 비밀번호 변경 — 직전 비밀번호 재사용 금지 (ISMS A-7) |
| 사용 시작 | T01-06 (비밀번호 변경) — `PasswordHistoryMapper`: 변경 시 이전 해시 INSERT → 최신 2개만 남기고 DELETE, 재사용 검사 시 최신 2개 조회. T01-01 에서는 테이블만 생성 |
| 보관 정책 | 사용자당 **최근 2개만 유지** — 비밀번호 변경 시 앱이 오래된 행 삭제 |
| 민감 정보 | `password_hash` 🔒 — 응답·로그 출력 금지 |

## 컬럼 명세
| # | 컬럼 | 타입 | NULL | 기본값 | 설명 |
|---|---|---|:-:|---|---|
| 1 | `history_id` | BIGINT | N | IDENTITY (ALWAYS) | 이력 ID (PK) |
| 2 | `user_id` | BIGINT | N | | 사용자 ID (FK → `app_user`) |
| 3 | `password_hash` 🔒 | VARCHAR(100) | N | | 과거 비밀번호 BCrypt 해시 |
| 4 | `created_at` | TIMESTAMPTZ | N | `now()` | 해당 비밀번호 사용 시작 시각 |

## 제약조건
| 이름 | 종류 | 내용 |
|---|---|---|
| `pk_password_history` | PK | `history_id` |
| `fk_password_history_user` | FK | `user_id` → `app_user(user_id)` — CASCADE 없음 (사용자는 물리 삭제하지 않음) |

## 인덱스
| 이름 | 컬럼 | 용도 |
|---|---|---|
| `pk_password_history` | (`history_id`) | PK |
| `idx_password_history_user` | (`user_id`, `created_at DESC`) | 사용자별 최근 이력 조회 |

## 권한
| 계정 | 권한 |
|---|---|
| `mirae_owner` | 소유자 (DDL) |
| `mirae_app` | SELECT, INSERT, UPDATE, DELETE (V1 기본 권한 — 오래된 이력 삭제 필요) |

## DDL
```sql
CREATE TABLE password_history (
    history_id    BIGINT       GENERATED ALWAYS AS IDENTITY,
    user_id       BIGINT       NOT NULL,
    password_hash VARCHAR(100) NOT NULL,
    created_at    TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CONSTRAINT pk_password_history PRIMARY KEY (history_id),
    CONSTRAINT fk_password_history_user FOREIGN KEY (user_id) REFERENCES app_user (user_id)
);

CREATE INDEX idx_password_history_user ON password_history (user_id, created_at DESC);

COMMENT ON TABLE password_history IS '비밀번호 이력 (직전 비밀번호 재사용 금지용, 사용자당 최근 2개 유지)';
COMMENT ON COLUMN password_history.history_id IS '이력 ID';
COMMENT ON COLUMN password_history.user_id IS '사용자 ID';
COMMENT ON COLUMN password_history.password_hash IS '과거 비밀번호 BCrypt 해시. 응답·로그 출력 금지';
COMMENT ON COLUMN password_history.created_at IS '해당 비밀번호 사용 시작 시각';
```

## 변경 이력
| 일자 | 마이그레이션 | Task | 내용 |
|---|---|---|---|
| 2026-12-01 | V2 | T01-01 | 최초 생성 |
