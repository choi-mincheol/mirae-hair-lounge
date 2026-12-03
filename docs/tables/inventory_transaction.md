# inventory_transaction — 재고 변동 이력

## 개요
| 항목 | 내용 |
|---|---|
| 한글명 | 재고 변동 이력 (원장) |
| 스키마 | `mirae` |
| 마이그레이션 | `V5__create_inventory.sql` (T05-01, 2026-12-03) |
| 관련 기능 | F-INV-02 입고, F-INV-03 조정, F-INV-04 이력, F-SAL-04/05 판매 확정·취소 — `docs/menus/M06-inventory.md` |
| 역할 | 모든 재고 증감의 원장. `inventory.quantity` 변경과 **같은 트랜잭션**에서 1건씩 남긴다 |
| Java | 유형·출처·사유 enum `InventoryTxnType`·`InventoryRefType`·`InventoryReasonCode` (T05-01), 등록·조회는 T05-02·T05-03 |
| 삭제 정책 | **수정·삭제 없음** — 잘못 넣었으면 반대 방향 조정으로 정정. 앱 계정의 `UPDATE`·`DELETE` 권한 회수 (2026-12-03 승인) |
| 수량 | 항상 양수 (1~99,999). 증감 방향은 `txn_type` — 증가: `INBOUND`·`SALE_CANCEL_IN`·`ADJUST_IN`, 감소: `SALE_OUT`·`ADJUST_OUT` |

## 컬럼 명세
| # | 컬럼 | 타입 | NULL | 기본값 | 설명 |
|---|---|---|:-:|---|---|
| 1 | `txn_id` | BIGINT | N | IDENTITY (ALWAYS) | 이력 ID (PK) |
| 2 | `sku_id` | BIGINT | N | | 옵션 ID (FK → `product_sku`) |
| 3 | `txn_type` | VARCHAR(20) | N | | 변동 유형: `INBOUND`, `SALE_OUT`, `SALE_CANCEL_IN`, `ADJUST_IN`, `ADJUST_OUT` |
| 4 | `quantity` | INTEGER | N | | 변동 수량 (1~99,999) |
| 5 | `quantity_after` | INTEGER | N | | 변동 후 현재고 (0 이상) |
| 6 | `ref_type` | VARCHAR(20) | N | | 발생 출처: `SALES_ORDER`(판매), `MANUAL`(직접 입력) |
| 7 | `ref_id` | BIGINT | Y | | 출처 ID (판매면 `order_id` — 판매 테이블 생성 후 연결, FK 없음) |
| 8 | `reason_code` | VARCHAR(20) | Y | | 조정 사유 (조정 시 필수): `DAMAGED`(파손), `LOST`(분실), `EXPIRED`(유통기한 폐기), `STOCKTAKE`(실사), `SAMPLE`(샘플 증정), `ETC`(기타) |
| 9 | `supplier_name` | VARCHAR(100) | Y | | 매입처명 (입고 시 선택 입력, 빈 문자열 금지) |
| 10 | `memo` | VARCHAR(500) | Y | | 메모 |
| 11 | `created_at` | TIMESTAMPTZ | N | `now()` | 발생 일시 |
| 12 | `created_by` | BIGINT | Y | | 처리자 user_id (FK 없음) |

## 제약조건
| 이름 | 종류 | 내용 |
|---|---|---|
| `pk_inventory_transaction` | PK | `txn_id` |
| `fk_inventory_transaction_sku` | FK | `sku_id` → `product_sku` |
| `ck_inventory_transaction_txn_type` | CHECK | 유형 5가지 |
| `ck_inventory_transaction_quantity` | CHECK | `quantity BETWEEN 1 AND 99999` |
| `ck_inventory_transaction_quantity_after` | CHECK | `quantity_after >= 0` |
| `ck_inventory_transaction_ref_type` | CHECK | `SALES_ORDER`, `MANUAL` |
| `ck_inventory_transaction_reason_code` | CHECK | NULL 또는 사유 6가지 |
| `ck_inventory_transaction_ref` | CHECK | 판매 출고·취소 입고 → `SALES_ORDER` + `ref_id` 필수 / 입고·조정 → `MANUAL` |
| `ck_inventory_transaction_reason` | CHECK | 조정(`ADJUST_IN`·`ADJUST_OUT`)은 `reason_code` 필수 |
| `ck_inventory_transaction_supplier_name` | CHECK | `supplier_name` 은 NULL 이거나 공백뿐이 아님 |

## 인덱스
| 이름 | 컬럼 | 용도 |
|---|---|---|
| `pk_inventory_transaction` | (`txn_id`) | PK |
| `idx_inventory_transaction_sku_created` | (`sku_id`, `created_at DESC`) | 옵션별 이력 |
| `idx_inventory_transaction_created` | (`created_at`) | 기간 조회 |
| `idx_inventory_transaction_ref` | (`ref_type`, `ref_id`) | 판매 건 → 재고 이력 추적 |

## 권한
| 계정 | 권한 |
|---|---|
| `mirae_owner` | 소유자 (DDL) |
| `mirae_app` | **SELECT, INSERT 만** — `UPDATE`·`DELETE` 회수 (원장 위변조 방지) |

## DDL
```sql
CREATE TABLE inventory_transaction (
    txn_id         BIGINT       GENERATED ALWAYS AS IDENTITY,
    sku_id         BIGINT       NOT NULL,
    txn_type       VARCHAR(20)  NOT NULL,
    quantity       INTEGER      NOT NULL,
    quantity_after INTEGER      NOT NULL,
    ref_type       VARCHAR(20)  NOT NULL,
    ref_id         BIGINT,
    reason_code    VARCHAR(20),
    supplier_name  VARCHAR(100),
    memo           VARCHAR(500),
    created_at     TIMESTAMPTZ  NOT NULL DEFAULT now(),
    created_by     BIGINT,
    CONSTRAINT pk_inventory_transaction PRIMARY KEY (txn_id),
    CONSTRAINT fk_inventory_transaction_sku FOREIGN KEY (sku_id) REFERENCES product_sku (sku_id),
    CONSTRAINT ck_inventory_transaction_txn_type
        CHECK (txn_type IN ('INBOUND', 'SALE_OUT', 'SALE_CANCEL_IN', 'ADJUST_IN', 'ADJUST_OUT')),
    CONSTRAINT ck_inventory_transaction_quantity CHECK (quantity BETWEEN 1 AND 99999),
    CONSTRAINT ck_inventory_transaction_quantity_after CHECK (quantity_after >= 0),
    CONSTRAINT ck_inventory_transaction_ref_type CHECK (ref_type IN ('SALES_ORDER', 'MANUAL')),
    CONSTRAINT ck_inventory_transaction_reason_code
        CHECK (reason_code IS NULL OR reason_code IN ('DAMAGED', 'LOST', 'EXPIRED', 'STOCKTAKE', 'SAMPLE', 'ETC')),
    CONSTRAINT ck_inventory_transaction_ref CHECK (
        (txn_type IN ('SALE_OUT', 'SALE_CANCEL_IN') AND ref_type = 'SALES_ORDER' AND ref_id IS NOT NULL)
        OR (txn_type IN ('INBOUND', 'ADJUST_IN', 'ADJUST_OUT') AND ref_type = 'MANUAL')
    ),
    CONSTRAINT ck_inventory_transaction_reason
        CHECK (txn_type NOT IN ('ADJUST_IN', 'ADJUST_OUT') OR reason_code IS NOT NULL),
    CONSTRAINT ck_inventory_transaction_supplier_name CHECK (supplier_name IS NULL OR btrim(supplier_name) <> '')
);

CREATE INDEX idx_inventory_transaction_sku_created ON inventory_transaction (sku_id, created_at DESC);
CREATE INDEX idx_inventory_transaction_created ON inventory_transaction (created_at);
CREATE INDEX idx_inventory_transaction_ref ON inventory_transaction (ref_type, ref_id);

COMMENT ON TABLE inventory_transaction IS '재고 변동 이력 (원장). 수정·삭제 없음 — 정정은 반대 방향 조정으로, 앱 계정은 조회·등록만 가능';
COMMENT ON COLUMN inventory_transaction.txn_id IS '이력 ID';
COMMENT ON COLUMN inventory_transaction.sku_id IS '옵션 ID (재고 단위)';
COMMENT ON COLUMN inventory_transaction.txn_type IS '변동 유형: INBOUND(입고), SALE_OUT(판매 출고), SALE_CANCEL_IN(판매 취소 입고), ADJUST_IN(조정 증가), ADJUST_OUT(조정 감소)';
COMMENT ON COLUMN inventory_transaction.quantity IS '변동 수량 (항상 양수, 1~99,999 — 방향은 txn_type)';
COMMENT ON COLUMN inventory_transaction.quantity_after IS '변동 후 현재고';
COMMENT ON COLUMN inventory_transaction.ref_type IS '발생 출처: SALES_ORDER(판매), MANUAL(직접 입력)';
COMMENT ON COLUMN inventory_transaction.ref_id IS '출처 ID (판매면 order_id)';
COMMENT ON COLUMN inventory_transaction.reason_code IS '조정 사유 (조정 시 필수): DAMAGED, LOST, EXPIRED, STOCKTAKE, SAMPLE, ETC';
COMMENT ON COLUMN inventory_transaction.supplier_name IS '매입처명 (입고 시 선택 입력)';
COMMENT ON COLUMN inventory_transaction.memo IS '메모';
COMMENT ON COLUMN inventory_transaction.created_at IS '발생 일시';
COMMENT ON COLUMN inventory_transaction.created_by IS '처리자 user_id';

REVOKE UPDATE, DELETE ON inventory_transaction FROM mirae_app;   -- 마이그레이션에서는 ${appUser} placeholder
```

## 변경 이력
| 일자 | 내용 | Task |
|---|---|---|
| 2026-12-03 | 최초 생성 (앱 계정 수정·삭제 권한 회수 — 사용자 승인) | T05-01 |
