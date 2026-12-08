# sales_order — 판매

## 개요
| 항목 | 내용 |
|---|---|
| 한글명 | 판매 |
| 스키마 | `mirae` |
| 마이그레이션 | `V6__create_sales_order.sql` (T06-01, 2026-12-08) |
| 관련 기능 | F-SAL-01~06 — `docs/menus/M05-sales.md` |
| 역할 | 판매 한 건. 상태 `DRAFT`(임시 저장) → `CONFIRMED`(확정, 재고 차감 — T06-03) → `CANCELED`(취소, 재고 복원 — T06-03) |
| Java | `domain/sales` (T06-01) |
| 금액 | **서버 계산** — 합계 = Σ 품목 금액(단가는 부가세 포함), 공급가액 = round(합계 / 1.1) (반올림), 세액 = 합계 − 공급가액. 화면이 보낸 금액은 쓰지 않는다 |
| 판매번호 | `SO-` + 판매일 `yyyyMMdd` + `-` + 4자리 (`doc_sequence` 채번, 하루 9,999건을 넘으면 자릿수가 늘어남) |
| 삭제 정책 | **DRAFT 만 물리 삭제**(품목 함께 삭제, T06-02). 확정 건은 삭제하지 않고 취소 |

## 컬럼 명세
| # | 컬럼 | 타입 | NULL | 기본값 | 설명 |
|---|---|---|:-:|---|---|
| 1 | `order_id` | BIGINT | N | IDENTITY | 판매 ID (PK) |
| 2 | `order_no` | VARCHAR(20) | N | | 판매번호 (유일) |
| 3 | `customer_id` | BIGINT | N | | 거래처 (FK → `customer`) |
| 4 | `order_date` | DATE | N | | 판매일 |
| 5 | `status` | VARCHAR(20) | N | `'DRAFT'` | `DRAFT`, `CONFIRMED`, `CANCELED` |
| 6 | `total_amount` | NUMERIC(12,0) | N | `0` | 합계 (부가세 포함) |
| 7 | `supply_amount` | NUMERIC(12,0) | N | `0` | 공급가액 |
| 8 | `vat_amount` | NUMERIC(12,0) | N | `0` | 세액 |
| 9 | `memo` | VARCHAR(500) | Y | | 메모 |
| 10 | `confirmed_at` | TIMESTAMPTZ | Y | | 확정 일시 |
| 11 | `confirmed_by` | BIGINT | Y | | 확정자 user_id |
| 12 | `canceled_at` | TIMESTAMPTZ | Y | | 취소 일시 |
| 13 | `canceled_by` | BIGINT | Y | | 취소자 user_id |
| 14 | `cancel_reason` | VARCHAR(200) | Y | | 취소 사유 (취소 시 필수) |
| 15 | `created_at` | TIMESTAMPTZ | N | `now()` | 등록 일시 |
| 16 | `created_by` | BIGINT | Y | | 등록자 user_id — 일반 사용자 취소 권한 판단 기준 (FK 없음) |
| 17 | `updated_at` | TIMESTAMPTZ | N | `now()` | 수정 일시 |
| 18 | `updated_by` | BIGINT | Y | | 수정자 user_id (FK 없음) |

## 제약조건
| 이름 | 종류 | 내용 |
|---|---|---|
| `pk_sales_order` | PK | `order_id` |
| `uk_sales_order_no` | UNIQUE | `order_no` |
| `fk_sales_order_customer` | FK | `customer_id` → `customer` (거래처는 논리 삭제라 CASCADE 없음) |
| `ck_sales_order_no` | CHECK | `^SO-[0-9]{8}-[0-9]{4,8}$` |
| `ck_sales_order_status` | CHECK | `DRAFT`, `CONFIRMED`, `CANCELED` — Java `SalesOrderStatus` 와 같음 |
| `ck_sales_order_total_amount` · `_supply_amount` · `_vat_amount` | CHECK | 각각 `>= 0` |
| `ck_sales_order_amount` | CHECK | `supply_amount + vat_amount = total_amount` |
| `ck_sales_order_confirm` | CHECK | DRAFT 가 아니면 `confirmed_at` 필수 (취소는 확정 건만) |
| `ck_sales_order_cancel` | CHECK | CANCELED 면 `canceled_at`·`cancel_reason` 필수 |
| `ck_sales_order_cancel_reason` | CHECK | 취소 사유는 공백만으로 쓸 수 없음 |

## 인덱스
| 이름 | 컬럼 | 용도 |
|---|---|---|
| `pk_sales_order` | (`order_id`) | PK |
| `uk_sales_order_no` | (`order_no`) | 판매번호 조회 |
| `idx_sales_order_customer_date` | (`customer_id`, `order_date` DESC) | 거래처별 판매 이력, 재구매 주기 |
| `idx_sales_order_date_status` | (`order_date`, `status`) | 기간 목록, 매출 집계 |

## 권한
| 계정 | 권한 |
|---|---|
| `mirae_owner` | 소유자 (DDL) |
| `mirae_app` | SELECT, INSERT, UPDATE, DELETE (V1 기본 권한) |

## DDL
```sql
CREATE TABLE sales_order (
    order_id      BIGINT        GENERATED ALWAYS AS IDENTITY,
    order_no      VARCHAR(20)   NOT NULL,
    customer_id   BIGINT        NOT NULL,
    order_date    DATE          NOT NULL,
    status        VARCHAR(20)   NOT NULL DEFAULT 'DRAFT',
    total_amount  NUMERIC(12,0) NOT NULL DEFAULT 0,
    supply_amount NUMERIC(12,0) NOT NULL DEFAULT 0,
    vat_amount    NUMERIC(12,0) NOT NULL DEFAULT 0,
    memo          VARCHAR(500),
    confirmed_at  TIMESTAMPTZ,
    confirmed_by  BIGINT,
    canceled_at   TIMESTAMPTZ,
    canceled_by   BIGINT,
    cancel_reason VARCHAR(200),
    created_at    TIMESTAMPTZ   NOT NULL DEFAULT now(),
    created_by    BIGINT,
    updated_at    TIMESTAMPTZ   NOT NULL DEFAULT now(),
    updated_by    BIGINT,
    CONSTRAINT pk_sales_order PRIMARY KEY (order_id),
    CONSTRAINT uk_sales_order_no UNIQUE (order_no),
    -- 거래처는 물리 삭제하지 않으므로 CASCADE 없이 기본 동작
    CONSTRAINT fk_sales_order_customer FOREIGN KEY (customer_id) REFERENCES customer (customer_id),
    CONSTRAINT ck_sales_order_no CHECK (order_no ~ '^SO-[0-9]{8}-[0-9]{4,8}$'),
    CONSTRAINT ck_sales_order_status CHECK (status IN ('DRAFT', 'CONFIRMED', 'CANCELED')),
    CONSTRAINT ck_sales_order_total_amount CHECK (total_amount >= 0),
    CONSTRAINT ck_sales_order_supply_amount CHECK (supply_amount >= 0),
    CONSTRAINT ck_sales_order_vat_amount CHECK (vat_amount >= 0),
    -- 공급가액 + 세액 = 합계 (부가세 포함 단가 기준)
    CONSTRAINT ck_sales_order_amount CHECK (supply_amount + vat_amount = total_amount),
    -- 확정·취소된 판매는 확정 일시가 있다 (취소는 확정 건만 가능)
    CONSTRAINT ck_sales_order_confirm CHECK (status = 'DRAFT' OR confirmed_at IS NOT NULL),
    -- 취소된 판매는 취소 일시·사유가 있다
    CONSTRAINT ck_sales_order_cancel CHECK (status <> 'CANCELED' OR (canceled_at IS NOT NULL AND cancel_reason IS NOT NULL)),
    CONSTRAINT ck_sales_order_cancel_reason CHECK (cancel_reason IS NULL OR btrim(cancel_reason) <> '')
);

CREATE INDEX idx_sales_order_customer_date ON sales_order (customer_id, order_date DESC);
CREATE INDEX idx_sales_order_date_status ON sales_order (order_date, status);

COMMENT ON TABLE sales_order IS '판매. 상태 DRAFT → CONFIRMED → CANCELED, DRAFT 만 수정·물리 삭제(품목 함께 삭제). 금액은 서버 계산';
COMMENT ON COLUMN sales_order.order_id IS '판매 ID';
COMMENT ON COLUMN sales_order.order_no IS '판매번호 SO-yyyyMMdd-0001 (판매일 기준 doc_sequence 채번)';
COMMENT ON COLUMN sales_order.customer_id IS '거래처 ID';
COMMENT ON COLUMN sales_order.order_date IS '판매일';
COMMENT ON COLUMN sales_order.status IS '상태: DRAFT(임시 저장), CONFIRMED(확정 — 재고 차감), CANCELED(취소 — 재고 복원)';
COMMENT ON COLUMN sales_order.total_amount IS '합계 (부가세 포함, 품목 금액 합 — 서버 계산)';
COMMENT ON COLUMN sales_order.supply_amount IS '공급가액 = round(합계 / 1.1)';
COMMENT ON COLUMN sales_order.vat_amount IS '세액 = 합계 - 공급가액';
COMMENT ON COLUMN sales_order.memo IS '메모';
COMMENT ON COLUMN sales_order.confirmed_at IS '확정 일시';
COMMENT ON COLUMN sales_order.confirmed_by IS '확정자 user_id';
COMMENT ON COLUMN sales_order.canceled_at IS '취소 일시';
COMMENT ON COLUMN sales_order.canceled_by IS '취소자 user_id';
COMMENT ON COLUMN sales_order.cancel_reason IS '취소 사유 (취소 시 필수)';
COMMENT ON COLUMN sales_order.created_at IS '등록 일시';
COMMENT ON COLUMN sales_order.created_by IS '등록자 user_id (일반 사용자 취소 권한 판단 기준)';
COMMENT ON COLUMN sales_order.updated_at IS '수정 일시';
COMMENT ON COLUMN sales_order.updated_by IS '수정자 user_id';
```

## 변경 이력
| 일자 | 내용 | Task |
|---|---|---|
| 2026-12-08 | 최초 생성 | T06-01 |
