# spring_session — 로그인 세션

## 개요
| 항목 | 내용 |
|---|---|
| 한글명 | 로그인 세션 (Spring Session JDBC) |
| 스키마 | `mirae` |
| 마이그레이션 | `V9__create_session_store.sql` (T11-01, 2026-12-16 승인) |
| 관련 기능 | F-AUTH-01 로그인·F-AUTH-02 로그아웃·세션 만료·동시 로그인 제한 — `LoginSessionManager`, `AbsoluteSessionTimeoutFilter`, 설계 `docs/02-architecture.md` 4장 |
| 구조 | **Spring Session JDBC 공식 PostgreSQL 스키마와 같다** — 라이브러리가 이 이름·컬럼으로 SQL 을 실행하므로 이름·타입을 바꾸지 않는다. 그래서 이 프로젝트의 제약 이름 규칙(`pk_{테이블}` 등)·`BIGINT IDENTITY`·`TIMESTAMPTZ` 규칙의 예외다 (시각은 epoch 밀리초 BIGINT) |
| 생성 주체 | Flyway 만 (`spring.session.jdbc.initialize-schema: never`) |
| 보관 | 로그인 동안만. 만료된 행은 앱이 1분마다 지운다(`spring.session.jdbc.cleanup-cron`). 로그아웃·강제 종료 시 즉시 삭제 |
| 보안 | 세션 ID 원문 저장 (Spring Session 기본 — 2026-12-16 사용자 승인: DB 는 127.0.0.1 에서만 접속, 앱 계정만 사용). 비밀번호·해시는 저장하지 않는다 (속성 테이블 참고) |

## 컬럼 명세
| # | 컬럼 | 타입 | NULL | 기본값 | 설명 |
|---|---|---|:-:|---|---|
| 1 | `primary_id` | CHAR(36) | N | | 내부 식별자 (UUID, PK — 세션 ID 가 바뀌어도 유지) |
| 2 | `session_id` | CHAR(36) | N | | 세션 ID (UUID) — 쿠키 `MIRAE_SID`(값은 Base64)로 전달. 로그인 성공 때마다 새로 발급 (세션 고정 방지) |
| 3 | `creation_time` | BIGINT | N | | 생성 시각 (epoch ms) = 로그인 시각 — 절대 만료 12시간 기준 |
| 4 | `last_access_time` | BIGINT | N | | 마지막 요청 시각 (epoch ms) |
| 5 | `max_inactive_interval` | INT | N | | 유휴 만료 (초) — 1800 (`mirae.auth.session-idle-timeout` 30분) |
| 6 | `expiry_time` | BIGINT | N | | 만료 예정 시각 (epoch ms) = 마지막 요청 + 유휴 만료 |
| 7 | `principal_name` | VARCHAR(100) | Y | | 사용자 검색용 이름 = 사용자 ID(`app_user.user_id`) 문자열 — 동시 로그인 한도·강제 종료에 사용 (**FK 없음**) |

## 제약조건
| 이름 | 종류 | 내용 |
|---|---|---|
| `spring_session_pk` | PK | `primary_id` |

## 인덱스
| 이름 | 컬럼 | 용도 |
|---|---|---|
| `spring_session_pk` | (`primary_id`) | PK |
| `spring_session_ix1` | (`session_id`) UNIQUE | 쿠키의 세션 ID 로 찾기 (매 요청) |
| `spring_session_ix2` | (`expiry_time`) | 만료 세션 정리 (1분마다) |
| `spring_session_ix3` | (`principal_name`) | 사용자별 세션 찾기 (동시 로그인 2개 제한, 역할 변경·비활성·비밀번호 초기화·본인 비밀번호 변경 시 종료) |

## 권한
| 계정 | 권한 |
|---|---|
| `mirae_owner` | 소유자 (DDL) |
| `mirae_app` | SELECT, INSERT, UPDATE, DELETE (V1 기본 권한 — 세션 갱신·만료 정리에 모두 필요) |

## DDL
```sql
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

CREATE UNIQUE INDEX spring_session_ix1 ON spring_session (session_id);
CREATE INDEX spring_session_ix2 ON spring_session (expiry_time);
CREATE INDEX spring_session_ix3 ON spring_session (principal_name);

COMMENT ON TABLE spring_session IS '로그인 세션 (Spring Session JDBC). 유휴 30분 만료, 로그인 후 12시간 절대 만료(앱 필터), 만료 행은 앱이 1분마다 삭제';
-- 컬럼 코멘트는 마이그레이션 V9 참고
```

## 변경 이력
| 일자 | 마이그레이션 | Task | 내용 |
|---|---|---|---|
| 2026-12-16 | V9 | T11-01 | 최초 생성 (JWT + Redis 세션 → 서버 세션 로그인 전환) |

## 세션 규칙 (T11-01)
| 규칙 | 값 | 처리 |
|---|---|---|
| 세션 생성 | 로그인 성공 때만 | `LoginSessionManager.start` (로그인 화면·실패한 로그인은 세션 없음 — `SessionCreationPolicy.NEVER`) |
| 세션 고정 방지 | 로그인 시 이전 세션 삭제 후 새 ID | `LoginSessionManager.start` |
| 유휴 만료 | 30분 (요청마다 연장) | Spring Session (`max_inactive_interval`) |
| 절대 만료 | 로그인 후 12시간 | `AbsoluteSessionTimeoutFilter` (`creation_time` 기준) |
| 동시 로그인 | 사용자당 2개 — 3번째 로그인 때 가장 오래된 세션 삭제 | `LoginSessionManager.start` |
| 강제 종료 | 역할 변경·비활성·비밀번호 초기화(대상 전부), 본인 비밀번호 변경(현재 세션 빼고) | `LoginSessionManager.endAllForUser` |
