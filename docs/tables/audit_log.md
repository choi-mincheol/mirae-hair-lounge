# audit_log — 감사 로그

## 개요
| 항목 | 내용 |
|---|---|
| 한글명 | 감사 로그 (로그 테이블) |
| 스키마 | `mirae` |
| 마이그레이션 | `V7__create_audit_log.sql` (T08-01, 2026-12-08) |
| 관련 기능 | F-SYS-01 감사 로그 기록(T08-01 1부·T08-01b 2부 — `AuditLogger`, `AuditLogMapper.insert`), F-SYS-02 조회(T08-02 ✅ — `AuditLogMapper.search`·`count`, `AuditLogQueryService`, 화면 `/admin/audit-logs`) — ISMS L-2 |
| 보관 정책 | **3년 보관**. 경과분 정리는 `mirae_owner` 권한의 운영 작업으로만 (앱 계정은 삭제 불가), 정리 자체도 `PURGE_LOG` 로 기록 (F-SYS-04) |
| 위변조 방지 | 앱 계정은 **SELECT·INSERT 만** — `UPDATE`·`DELETE` 회수 (ISMS L-3) |
| 개인정보 | `detail` 의 개인정보(휴대폰·대표자명 등)는 **마스킹해서** 저장, 비밀번호·해시·토큰은 저장 금지 (`AuditChanges` 가 거부) |

## 컬럼 명세
| # | 컬럼 | 타입 | NULL | 기본값 | 설명 |
|---|---|---|:-:|---|---|
| 1 | `audit_id` | BIGINT | N | IDENTITY (ALWAYS) | 감사 로그 ID (PK) |
| 2 | `user_id` | BIGINT | Y | | 행위자 사용자 ID — 시스템 작업 시 NULL (**FK 없음**) |
| 3 | `login_id` | VARCHAR(20) | Y | | 행위자 아이디 스냅샷 (기록 시점 값 — 등록 SQL 이 `app_user` 에서 읽음) |
| 4 | `action` | VARCHAR(30) | N | | 행위 (`AuditAction`): `CREATE`, `UPDATE`, `DELETE`, `CONFIRM`, `CANCEL`, `ADJUST`, `UNLOCK`, `RESET_PASSWORD`, `CHANGE_ROLE`, `CHANGE_PASSWORD`, `VIEW_PERSONAL_INFO`, `DOWNLOAD`, `PURGE_LOG` |
| 5 | `target_type` | VARCHAR(30) | N | | 대상 종류 (`AuditTargetType`): `USER`, `CUSTOMER`, `SALES_ORDER`, `PRODUCT_CATEGORY`, `PRODUCT`, `PRODUCT_SKU`, `INVENTORY`, `AUDIT_LOG`, `LOGIN_HISTORY`, `RECEIPT`(수금, V8) |
| 6 | `target_id` | BIGINT | Y | | 대상 ID |
| 7 | `detail` | JSONB | Y | | 상세 (JSON 객체) — 예: `{"target": {"code": "SO-20261208-0001"}, "changes": {"role": {"before": "USER", "after": "ADMIN"}}}` |
| 8 | `client_ip` | VARCHAR(45) | Y | | 요청 IP (`getRemoteAddr()`, 요청 밖 작업은 NULL) |
| 9 | `created_at` | TIMESTAMPTZ | N | `now()` | 발생 일시 |

> `user_id` 에 FK 를 걸지 않는 이유: 로그는 사용자 상태와 무관하게 보존해야 한다 (접속기록과 같음).
> `CHANGE_PASSWORD` 는 설계서(08-table-spec 12장)의 목록에 T08-01 에서 추가했다 (본인 비밀번호 변경 기록, 2026-12-08 사용자 결정). 대상 종류도 CHECK 로 고정했다.

## 제약조건
| 이름 | 종류 | 내용 |
|---|---|---|
| `pk_audit_log` | PK | `audit_id` |
| `ck_audit_log_action` | CHECK | `action` 이 위 13개 중 하나 (`AuditAction` 과 같음 — `AuditLogMapperTest` 가 확인) |
| `ck_audit_log_target_type` | CHECK | `target_type` 이 위 10개 중 하나 (`AuditTargetType` 과 같음) — V8 에서 `RECEIPT` 추가 (아래 "V8 변경") |
| `ck_audit_log_detail` | CHECK | `detail IS NULL OR jsonb_typeof(detail) = 'object'` |

## 인덱스
| 이름 | 컬럼 | 용도 |
|---|---|---|
| `pk_audit_log` | (`audit_id`) | PK |
| `idx_audit_log_created` | (`created_at`) | 기간 조회, 보관기간 정리 |
| `idx_audit_log_target` | (`target_type`, `target_id`) | 대상별 이력 (예: 이 판매의 변경 이력) |
| `idx_audit_log_user` | (`user_id`, `created_at DESC`) | 사용자별 이력 |

## 권한
| 계정 | 권한 |
|---|---|
| `mirae_owner` | 소유자 (DDL, 보관기간 경과분 삭제) |
| `mirae_app` | **SELECT, INSERT 만** (V1 기본 권한에서 `UPDATE`, `DELETE` 회수) |

## DDL
```sql
CREATE TABLE audit_log (
    audit_id    BIGINT       GENERATED ALWAYS AS IDENTITY,
    user_id     BIGINT,
    login_id    VARCHAR(20),
    action      VARCHAR(30)  NOT NULL,
    target_type VARCHAR(30)  NOT NULL,
    target_id   BIGINT,
    detail      JSONB,
    client_ip   VARCHAR(45),
    created_at  TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CONSTRAINT pk_audit_log PRIMARY KEY (audit_id),
    CONSTRAINT ck_audit_log_action
        CHECK (action IN ('CREATE', 'UPDATE', 'DELETE', 'CONFIRM', 'CANCEL', 'ADJUST', 'UNLOCK', 'RESET_PASSWORD',
                          'CHANGE_ROLE', 'CHANGE_PASSWORD', 'VIEW_PERSONAL_INFO', 'DOWNLOAD', 'PURGE_LOG')),
    CONSTRAINT ck_audit_log_target_type
        CHECK (target_type IN ('USER', 'CUSTOMER', 'SALES_ORDER', 'PRODUCT_CATEGORY', 'PRODUCT', 'PRODUCT_SKU',
                               'INVENTORY', 'AUDIT_LOG', 'LOGIN_HISTORY')),
    CONSTRAINT ck_audit_log_detail CHECK (detail IS NULL OR jsonb_typeof(detail) = 'object')
);

CREATE INDEX idx_audit_log_created ON audit_log (created_at);
CREATE INDEX idx_audit_log_target ON audit_log (target_type, target_id);
CREATE INDEX idx_audit_log_user ON audit_log (user_id, created_at DESC);

COMMENT ON TABLE audit_log IS '감사 로그 (로그). 3년 보관, 앱 계정은 조회·등록만 가능';
COMMENT ON COLUMN audit_log.audit_id IS '감사 로그 ID';
COMMENT ON COLUMN audit_log.user_id IS '행위자 사용자 ID (시스템 작업 시 NULL, FK 없음)';
COMMENT ON COLUMN audit_log.login_id IS '행위자 아이디 스냅샷 (기록 시점 값)';
COMMENT ON COLUMN audit_log.action IS '행위: CREATE, UPDATE, DELETE, CONFIRM, CANCEL, ADJUST, UNLOCK, RESET_PASSWORD, CHANGE_ROLE, CHANGE_PASSWORD, VIEW_PERSONAL_INFO, DOWNLOAD, PURGE_LOG';
COMMENT ON COLUMN audit_log.target_type IS '대상 종류: USER, CUSTOMER, SALES_ORDER, PRODUCT_CATEGORY, PRODUCT, PRODUCT_SKU, INVENTORY, AUDIT_LOG, LOGIN_HISTORY';
COMMENT ON COLUMN audit_log.target_id IS '대상 ID';
COMMENT ON COLUMN audit_log.detail IS '상세 (JSON 객체) — 대상 식별 정보, 바뀐 항목의 변경 전·후. 개인정보는 마스킹, 비밀번호·해시·토큰 저장 금지';
COMMENT ON COLUMN audit_log.client_ip IS '요청 IP (IPv6 최대 45자, 요청 밖 작업은 NULL)';
COMMENT ON COLUMN audit_log.created_at IS '발생 일시';

-- 로그 위변조 방지 (ISMS L-3): 앱 계정의 수정·삭제 권한 회수
REVOKE UPDATE, DELETE ON audit_log FROM mirae_app;   -- 마이그레이션에서는 ${appUser} placeholder
```

### V8 변경 (T09-01 — 대상 종류에 수금 추가)
위 `CREATE TABLE` 은 V7 원문이다 (`TableDocsCoverageTest` 가 마이그레이션의 CREATE 문과 비교). V8 이 대상 종류 CHECK 만 바꿨다 — 기존 행·권한은 그대로.
```sql
ALTER TABLE audit_log DROP CONSTRAINT ck_audit_log_target_type;
ALTER TABLE audit_log ADD CONSTRAINT ck_audit_log_target_type
    CHECK (target_type IN ('USER', 'CUSTOMER', 'SALES_ORDER', 'PRODUCT_CATEGORY', 'PRODUCT', 'PRODUCT_SKU',
                           'INVENTORY', 'AUDIT_LOG', 'LOGIN_HISTORY', 'RECEIPT'));
```

## 변경 이력
| 일자 | 마이그레이션 | Task | 내용 |
|---|---|---|---|
| 2026-12-08 | V7 | T08-01 | 최초 생성 |
| 2026-12-09 | V8 | T09-01 | 대상 종류 CHECK 에 `RECEIPT`(수금) 추가 |

## 기록 규칙 (T08-01 1부·T08-01b 2부 — 상세: `../menus/M09-system.md` 1.1)
| 상황 | action | target_type | 트랜잭션 |
|---|---|---|---|
| 사용자 등록 / 이름·상태 수정 | `CREATE` / `UPDATE` | `USER` | 업무와 같은 트랜잭션 |
| 역할 변경 / 잠금 해제(LOCKED → ACTIVE) | `CHANGE_ROLE` / `UNLOCK` (한 요청에 한 줄 — 역할 변경 > 잠금 해제 > 수정) | `USER` | 같은 트랜잭션 |
| 관리자 비밀번호 초기화 / 본인 비밀번호 변경 | `RESET_PASSWORD` / `CHANGE_PASSWORD` | `USER` | 같은 트랜잭션 |
| 거래처 연락처 원문 조회 / 거래명세서 대표자명 원문 | `VIEW_PERSONAL_INFO` | `CUSTOMER` | **별도 트랜잭션** (조회는 읽기 전용) — 기록 실패 시 원문을 주지 않는다 |
| 판매 등록 / 수정 / 삭제(임시 저장) / 확정 / 취소 | `CREATE` / `UPDATE` / `DELETE` / `CONFIRM` / `CANCEL` | `SALES_ORDER` | 같은 트랜잭션 (단가 직접 변경은 detail 의 `priceOverrides`) |
| 카테고리 등록 / 수정 / 삭제 (T08-01b) | `CREATE` / `UPDATE` / `DELETE` | `PRODUCT_CATEGORY` | 같은 트랜잭션 |
| 상품 등록(옵션 목록 포함) / 수정·판매상태 일괄 / 삭제 (T08-01b) | `CREATE` / `UPDATE` / `DELETE` | `PRODUCT` | 같은 트랜잭션 |
| 옵션 추가 / 수정·판매상태 / 삭제 (T08-01b) | `CREATE` / `UPDATE` / `DELETE` | `PRODUCT_SKU` | 같은 트랜잭션 |
| 거래처 등록 / 수정·상태 변경 / 삭제 (T08-01b) | `CREATE` / `UPDATE` / `DELETE` | `CUSTOMER` | 같은 트랜잭션 (대표자명·휴대폰 마스킹) |
| 재고 입고 / 조정(증가·감소) (T08-01b) | `CREATE` / `ADJUST` | `INVENTORY` (target_id = 옵션 ID) | 같은 트랜잭션 (재고 이력과 함께) |
| 수금 등록 / 삭제 (T09-01) | `CREATE` / `DELETE` | `RECEIPT` | 같은 트랜잭션 (거래처 코드·상호, 수금일·금액·방법, 메모는 `hasMemo` 만) |

- 같은 트랜잭션: 기록이 실패하면 업무도 취소, 업무가 실패하면 기록도 없음 — 기록 없는 변경이 생기지 않는다
- 비밀번호·해시·토큰은 detail 에 넣지 않는다 (`AuditChanges` 가 그런 이름의 항목을 거부)
