# login_history — 접속기록

## 개요
| 항목 | 내용 |
|---|---|
| 한글명 | 접속기록 (로그 테이블) |
| 스키마 | `mirae` |
| 마이그레이션 | `V2__create_app_user_and_login_history.sql` (T01-01, 2026-12-01) |
| 관련 기능 | F-AUTH-08 접속기록 저장(T01-08 ✅ — `LoginHistoryMapper.insert`, `LoginHistoryRecorder`), F-SYS-03 접속기록 조회(T08-02b ✅ — `LoginHistoryMapper.search`·`count`·`repeatedFailures`, `LoginHistoryQueryService`) — ISMS 2.9.4 |
| 보관 정책 | **1년 이상 보관**. 경과분 정리는 `mirae_owner` 권한의 운영 스크립트로만 (앱 계정은 삭제 불가) |
| 위변조 방지 | 앱 계정은 **SELECT·INSERT 만** — `UPDATE`·`DELETE` 회수 (ISMS L-3) |
| 개인정보 | `login_id` 는 비밀번호를 아이디 칸에 잘못 입력한 경우가 있을 수 있어 조회 화면에서 마스킹 — T08-02b: **없는 아이디 시도(`user_id` NULL)만** 앞 2글자 + `****` (`Masking.loginId`), 등록된 계정은 원문 |

## 컬럼 명세
| # | 컬럼 | 타입 | NULL | 기본값 | 설명 |
|---|---|---|:-:|---|---|
| 1 | `history_id` | BIGINT | N | IDENTITY (ALWAYS) | 기록 ID (PK) |
| 2 | `user_id` | BIGINT | Y | | 사용자 ID — 없는 아이디로 시도 시 NULL (**FK 없음**) |
| 3 | `login_id` | VARCHAR(50) | N | | 입력된 아이디 (50자 초과분 절삭) |
| 4 | `event_type` | VARCHAR(20) | N | | 이벤트: `LOGIN_SUCCESS`, `LOGIN_FAIL`, `ACCOUNT_LOCKED`, `LOGOUT` (V9 에서 `TOKEN_REUSE` 제거 — T11-01) |
| 5 | `fail_reason` | VARCHAR(30) | Y | | 실패 사유 (로그인 응답에는 미노출, 관리자 접속기록 화면에만 한글로 — T08-02b): `BAD_CREDENTIALS`, `LOCKED`, `DISABLED`, `RATE_LIMITED` |
| 6 | `client_ip` | VARCHAR(45) | N | | 접속 IP (IPv6 최대 45자) |
| 7 | `user_agent` | VARCHAR(300) | Y | | 브라우저 정보 (300자 절삭) |
| 8 | `created_at` | TIMESTAMPTZ | N | `now()` | 발생 일시 |

> `user_id` 에 FK 를 걸지 않는 이유: 없는 아이디로 시도한 기록도 남겨야 하고(NULL), 로그는 사용자 상태와 무관하게 보존해야 한다.

## 제약조건
| 이름 | 종류 | 내용 |
|---|---|---|
| `pk_login_history` | PK | `history_id` |
| `ck_login_history_event_type` | CHECK | `event_type IN ('LOGIN_SUCCESS', 'LOGIN_FAIL', 'ACCOUNT_LOCKED', 'LOGOUT')` (V9 에서 다시 만듦) |
| `ck_login_history_fail_reason` | CHECK | `fail_reason IS NULL OR fail_reason IN ('BAD_CREDENTIALS', 'LOCKED', 'DISABLED', 'RATE_LIMITED')` |

## 인덱스
| 이름 | 컬럼 | 용도 |
|---|---|---|
| `pk_login_history` | (`history_id`) | PK |
| `idx_login_history_created` | (`created_at`) | 기간 조회, 보관기간 정리 |
| `idx_login_history_user` | (`user_id`, `created_at DESC`) | 사용자별 이력 |

## 권한
| 계정 | 권한 |
|---|---|
| `mirae_owner` | 소유자 (DDL, 보관기간 경과분 삭제) |
| `mirae_app` | **SELECT, INSERT 만** (V1 기본 권한에서 `UPDATE`, `DELETE` 회수) |

## DDL
```sql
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

-- 로그 위변조 방지 (ISMS L-3): 앱 계정의 수정·삭제 권한 회수
REVOKE UPDATE, DELETE ON login_history FROM mirae_app;   -- 마이그레이션에서는 ${appUser} placeholder
```

> 아래 DDL 은 최초 생성(V2) 그대로다. V9 에서 바뀐 부분은 "변경 이력" 아래 SQL 참고.

## 변경 이력
| 일자 | 마이그레이션 | Task | 내용 |
|---|---|---|---|
| 2026-12-01 | V2 | T01-01 | 최초 생성 |
| 2026-12-16 | V9 | T11-01 | 이벤트에서 `TOKEN_REUSE`(Refresh Token 재사용 탐지) 제거 — 세션 로그인 전환으로 재발급 토큰이 없어짐. 기존 행도 다시 검사되므로 `TOKEN_REUSE` 기록이 있는 개발 DB 는 초기화 필요 (`docs/10-dev-environment.md`) |

```sql
-- V9 (T11-01)
ALTER TABLE login_history DROP CONSTRAINT ck_login_history_event_type;
ALTER TABLE login_history ADD CONSTRAINT ck_login_history_event_type
    CHECK (event_type IN ('LOGIN_SUCCESS', 'LOGIN_FAIL', 'ACCOUNT_LOCKED', 'LOGOUT'));
COMMENT ON COLUMN login_history.event_type IS '이벤트: LOGIN_SUCCESS, LOGIN_FAIL, ACCOUNT_LOCKED, LOGOUT';
```

## 기록 규칙 (T01-08)
| 상황 | event_type | fail_reason | user_id |
|---|---|---|---|
| 로그인 성공 | `LOGIN_SUCCESS` | | 사용자 |
| 비밀번호 틀림 | `LOGIN_FAIL` | `BAD_CREDENTIALS` | 사용자 |
| 없는 아이디 | `LOGIN_FAIL` | `BAD_CREDENTIALS` | NULL |
| 비활성 계정 | `LOGIN_FAIL` | `DISABLED` | 사용자 |
| 잠금 중 시도 | `LOGIN_FAIL` | `LOCKED` | 사용자 |
| IP 요청 한도 초과 | `LOGIN_FAIL` | `RATE_LIMITED` | NULL (조회 전 차단) |
| 연속 실패로 잠기는 순간 | `LOGIN_FAIL`(BAD_CREDENTIALS) 다음에 `ACCOUNT_LOCKED` | `LOCKED` | 사용자 |
| 로그아웃 (API·화면 폼) | `LOGOUT` | | 사용자 (아이디는 DB 조회) |

- 별도 트랜잭션(REQUIRES_NEW)으로 저장 — 로그인 트랜잭션 결과와 무관하게 남고, 저장 실패가 로그인 트랜잭션을 망가뜨리지 않음
- 저장 실패 시 사용자 동작은 계속 진행하고 애플리케이션 로그에 ERROR (예외 종류만 — 입력값 미노출)
- 길이 제한 초과분은 잘라서 저장 (login_id 50, client_ip 45, user_agent 300). 빈 아이디·IP 는 `(unknown)`
- IP 는 `getRemoteAddr()` (개인 PC 단독 운영 — 위조 가능한 `X-Forwarded-For` 미사용)
