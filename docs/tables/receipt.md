# receipt — 수금

## 개요
| 항목 | 내용 |
|---|---|
| 한글명 | 수금 (받은 돈 기록) |
| 스키마 | `mirae` |
| 마이그레이션 | `V8__create_receipt.sql` (T09-01, 2026-12-09) |
| 관련 기능 | F-RCV-01~04 — `docs/menus/M08-receivable.md` |
| Java | `domain/receivable` — `ReceiptMapper`, `ReceiptInsertParam`, `ReceiptMethod`, 미수금 집계 `ReceivableMapper` |
| 미수금 | 저장하지 않고 계산한다: 기준일까지의 확정 판매 합계(`sales_order`) - 기준일까지의 수금 합계 (거래처 단위, 판매 건과 1:1 매칭하지 않음) |
| 삭제 정책 | 논리 삭제 (`is_deleted`) — 잘못 입력한 수금은 관리자가 삭제 후 다시 등록. 수정 기능 없음. 삭제된 수금은 미수금·내역·존재 확인에서 빠진다 |
| 금융정보 | 계좌번호·카드번호 등은 칼럼이 없다 (수집 금지 — 방법 구분만). 메모에도 넣지 않게 화면이 안내 |
| 감사 로그 | 등록 `CREATE`·삭제 `DELETE` · `RECEIPT` (`audit_log`, V8 에서 대상 종류 추가) |

## 컬럼 명세
| # | 컬럼 | 타입 | NULL | 기본값 | 설명 |
|---|---|---|:-:|---|---|
| 1 | `receipt_id` | BIGINT | N | IDENTITY (ALWAYS) | 수금 ID (PK) |
| 2 | `customer_id` | BIGINT | N | | 거래처 ID (FK → `customer`) |
| 3 | `receipt_date` | DATE | N | | 수금일 (앱 규칙: 1년 전 ~ 오늘) |
| 4 | `amount` | NUMERIC(12,0) | N | | 수금액 (원, 0 보다 큼) |
| 5 | `method` | VARCHAR(20) | N | | 수금 방법: `CASH`, `TRANSFER`, `CARD`, `ETC` |
| 6 | `memo` | VARCHAR(200) | Y | | 메모 (금융정보 입력 금지) |
| 7 | `is_deleted` | BOOLEAN | N | `FALSE` | 논리 삭제 여부 |
| 8 | `deleted_at` | TIMESTAMPTZ | Y | | 삭제 일시 (삭제 시 필수 — `ck_receipt_deleted`) |
| 9 | `deleted_by` | BIGINT | Y | | 삭제자 user_id (FK 없음) |
| 10 | `created_at` | TIMESTAMPTZ | N | `now()` | 등록 일시 |
| 11 | `created_by` | BIGINT | Y | | 등록자 user_id (FK 없음) |
| 12 | `updated_at` | TIMESTAMPTZ | N | `now()` | 수정 일시 (삭제 시 갱신) |
| 13 | `updated_by` | BIGINT | Y | | 수정자 user_id (FK 없음) |

## 제약조건
| 이름 | 종류 | 내용 |
|---|---|---|
| `pk_receipt` | PK | `receipt_id` |
| `fk_receipt_customer` | FK | `customer_id` → `customer` (CASCADE 없음 — 수금 기록이 있는 거래처는 앱이 삭제를 막는다, 409 `CUSTOMER_HAS_RECEIPTS`) |
| `ck_receipt_amount` | CHECK | `amount > 0` |
| `ck_receipt_method` | CHECK | `method IN ('CASH', 'TRANSFER', 'CARD', 'ETC')` — Java `ReceiptMethod` |
| `ck_receipt_deleted` | CHECK | `NOT is_deleted OR deleted_at IS NOT NULL` |

## 인덱스
| 이름 | 컬럼 | 용도 |
|---|---|---|
| `pk_receipt` | (`receipt_id`) | PK |
| `idx_receipt_customer_date` | (`customer_id`, `receipt_date DESC`) WHERE `is_deleted = FALSE` | 거래처별 수금 내역, 미수금 계산 |
| `idx_receipt_date` | (`receipt_date`) WHERE `is_deleted = FALSE` | 전체 거래처 수금 내역 기간 조회 |

## 권한
| 계정 | 권한 |
|---|---|
| `mirae_owner` | 소유자 (DDL) |
| `mirae_app` | SELECT, INSERT, UPDATE, DELETE (V1 기본 권한) — 논리 삭제에 UPDATE 가 필요해 회수하지 않는다. 변경 이력은 감사 로그로 |

## DDL
```sql
CREATE TABLE receipt (
    receipt_id   BIGINT        GENERATED ALWAYS AS IDENTITY,
    customer_id  BIGINT        NOT NULL,
    receipt_date DATE          NOT NULL,
    amount       NUMERIC(12,0) NOT NULL,
    method       VARCHAR(20)   NOT NULL,
    memo         VARCHAR(200),
    is_deleted   BOOLEAN       NOT NULL DEFAULT FALSE,
    deleted_at   TIMESTAMPTZ,
    deleted_by   BIGINT,
    created_at   TIMESTAMPTZ   NOT NULL DEFAULT now(),
    created_by   BIGINT,
    updated_at   TIMESTAMPTZ   NOT NULL DEFAULT now(),
    updated_by   BIGINT,
    CONSTRAINT pk_receipt PRIMARY KEY (receipt_id),
    -- 거래처는 물리 삭제하지 않으므로 CASCADE 없이 기본 동작 (수금 기록이 있는 거래처는 앱이 삭제를 막는다)
    CONSTRAINT fk_receipt_customer FOREIGN KEY (customer_id) REFERENCES customer (customer_id),
    CONSTRAINT ck_receipt_amount CHECK (amount > 0),
    CONSTRAINT ck_receipt_method CHECK (method IN ('CASH', 'TRANSFER', 'CARD', 'ETC')),
    -- 삭제된 수금은 삭제 일시가 있다
    CONSTRAINT ck_receipt_deleted CHECK (NOT is_deleted OR deleted_at IS NOT NULL)
);

CREATE INDEX idx_receipt_customer_date ON receipt (customer_id, receipt_date DESC) WHERE is_deleted = FALSE;
CREATE INDEX idx_receipt_date ON receipt (receipt_date) WHERE is_deleted = FALSE;
```

## 변경 이력
| 일자 | 내용 | Task |
|---|---|---|
| 2026-12-09 | 최초 생성 (V8) — 정의서 계획의 V9 에서 V8 로 (특별 단가보다 먼저 구현) | T09-01 |
