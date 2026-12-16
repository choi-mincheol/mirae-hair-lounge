# spring_session_attributes — 로그인 세션 속성

## 개요
| 항목 | 내용 |
|---|---|
| 한글명 | 로그인 세션 속성 (Spring Session JDBC) |
| 스키마 | `mirae` |
| 마이그레이션 | `V9__create_session_store.sql` (T11-01, 2026-12-16 승인) |
| 관련 기능 | 로그인 사용자 정보 보관 — `LoginSessionManager` (보안 컨텍스트 저장) |
| 구조 | Spring Session JDBC 공식 PostgreSQL 스키마와 같다 (이름·타입 변경 금지 — [spring_session.md](spring_session.md) 참고) |
| 담는 값 | `SPRING_SECURITY_CONTEXT`(로그인 사용자 `LoginUser`: 사용자 ID·이름·역할·비밀번호 변경 필요 여부, Java 직렬화), `PRINCIPAL_NAME_INDEX_NAME`(사용자 ID). **비밀번호·해시·토큰 없음** (`LoginFlowIntegrationTest` 가 확인) |
| 보관 | 세션과 함께 — 세션이 지워지면 FK `ON DELETE CASCADE` 로 함께 삭제 |

## 컬럼 명세
| # | 컬럼 | 타입 | NULL | 기본값 | 설명 |
|---|---|---|:-:|---|---|
| 1 | `session_primary_id` | CHAR(36) | N | | 세션 내부 식별자 (FK → `spring_session.primary_id`) |
| 2 | `attribute_name` | VARCHAR(200) | N | | 속성 이름 |
| 3 | `attribute_bytes` | BYTEA | N | | 속성 값 (Java 직렬화) |

## 제약조건
| 이름 | 종류 | 내용 |
|---|---|---|
| `spring_session_attributes_pk` | PK | (`session_primary_id`, `attribute_name`) |
| `spring_session_attributes_fk` | FK | `session_primary_id` → `spring_session (primary_id)` ON DELETE CASCADE |

## 인덱스
| 이름 | 컬럼 | 용도 |
|---|---|---|
| `spring_session_attributes_pk` | (`session_primary_id`, `attribute_name`) | PK — 세션의 속성 읽기 |

## 권한
| 계정 | 권한 |
|---|---|
| `mirae_owner` | 소유자 (DDL) |
| `mirae_app` | SELECT, INSERT, UPDATE, DELETE (V1 기본 권한) |

## DDL
```sql
CREATE TABLE spring_session_attributes (
    session_primary_id CHAR(36)     NOT NULL,
    attribute_name     VARCHAR(200) NOT NULL,
    attribute_bytes    BYTEA        NOT NULL,
    CONSTRAINT spring_session_attributes_pk PRIMARY KEY (session_primary_id, attribute_name),
    CONSTRAINT spring_session_attributes_fk FOREIGN KEY (session_primary_id) REFERENCES spring_session (primary_id) ON DELETE CASCADE
);

COMMENT ON TABLE spring_session_attributes IS '로그인 세션 속성 (Spring Session JDBC) — 보안 컨텍스트(LoginUser: 사용자 ID·이름·역할·비밀번호 변경 필요 여부). 비밀번호·해시 없음';
-- 컬럼 코멘트는 마이그레이션 V9 참고
```

## 변경 이력
| 일자 | 마이그레이션 | Task | 내용 |
|---|---|---|---|
| 2026-12-16 | V9 | T11-01 | 최초 생성 |
