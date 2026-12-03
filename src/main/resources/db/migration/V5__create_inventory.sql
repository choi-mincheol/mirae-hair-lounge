-- =====================================================================
-- V5: 현재고 · 재고 변동 이력 테이블 (T05-01, 2026-12-03 승인)
--
-- 설계: docs/08-table-spec.md 7장·8장, 테이블 명세·DDL 문서: docs/tables/{inventory, inventory_transaction}.md
-- 원칙 (docs/menus/M06-inventory.md 1장)
--   - 재고는 옵션(product_sku)별로 센다. 현재고는 inventory.quantity 한 곳이 원천
--   - 모든 증감은 inventory_transaction 1건과 함께 같은 트랜잭션에서 (SELECT ... FOR UPDATE 로 행 잠금 후)
--   - 이력은 수정·삭제하지 않는다 — 잘못 넣었으면 반대 방향 조정으로 정정 (앱 계정의 UPDATE·DELETE 권한 회수, 2026-12-03 승인)
-- 실행 계정: mirae_owner (Flyway). 앱 계정(${appUser})의 DML 권한은 V1 의 ALTER DEFAULT PRIVILEGES 로 자동 부여된다.
-- =====================================================================


-- ---------------------------------------------------------------------
-- 1) inventory — 현재고 (옵션당 1행)
--    옵션을 만들 때 같은 트랜잭션에서 수량 0 으로 만든다 (앱: InventoryCommandService.openStock).
--    수량 음수는 DB 가 막는다 (동시 출고가 앱 검사를 지나쳐도 최종 방어).
-- ---------------------------------------------------------------------
CREATE TABLE inventory (
    sku_id          BIGINT      NOT NULL,
    quantity        INTEGER     NOT NULL DEFAULT 0,
    last_inbound_at TIMESTAMPTZ,
    updated_at      TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_by      BIGINT,
    CONSTRAINT pk_inventory PRIMARY KEY (sku_id),
    -- 옵션은 물리 삭제하지 않으므로 CASCADE 없이 기본 동작
    CONSTRAINT fk_inventory_sku FOREIGN KEY (sku_id) REFERENCES product_sku (sku_id),
    CONSTRAINT ck_inventory_quantity CHECK (quantity >= 0)
);

COMMENT ON TABLE inventory IS '현재고 (옵션당 1행, 현재고의 단일 원천). 변경은 행 잠금 후 이력과 같은 트랜잭션에서';
COMMENT ON COLUMN inventory.sku_id IS '옵션 ID (재고 단위)';
COMMENT ON COLUMN inventory.quantity IS '현재고 (음수 불가)';
COMMENT ON COLUMN inventory.last_inbound_at IS '최근 입고 일시 (화면 표시용)';
COMMENT ON COLUMN inventory.updated_at IS '최근 변동 일시';
COMMENT ON COLUMN inventory.updated_by IS '최근 변동자 user_id';


-- ---------------------------------------------------------------------
-- 2) inventory_transaction — 재고 변동 이력 (원장)
--    수량은 항상 양수, 증감 방향은 txn_type 으로 판단한다.
--    판매 출고·판매 취소 입고는 판매 건(ref_id)이 꼭 있어야 하고, 조정은 사유가 꼭 있어야 한다.
-- ---------------------------------------------------------------------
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
    -- 판매 출고·취소 입고는 판매 건에서만, 입고·조정은 직접 입력(MANUAL)에서만
    CONSTRAINT ck_inventory_transaction_ref CHECK (
        (txn_type IN ('SALE_OUT', 'SALE_CANCEL_IN') AND ref_type = 'SALES_ORDER' AND ref_id IS NOT NULL)
        OR (txn_type IN ('INBOUND', 'ADJUST_IN', 'ADJUST_OUT') AND ref_type = 'MANUAL')
    ),
    -- 조정은 사유 필수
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

-- 원장 위변조 방지 (2026-12-03 승인): 앱 계정은 재고 이력을 수정·삭제할 수 없다 (조회·등록만)
-- V1 의 기본 권한으로 받은 UPDATE, DELETE 를 회수한다
REVOKE UPDATE, DELETE ON inventory_transaction FROM ${appUser};


-- ---------------------------------------------------------------------
-- 3) 이미 등록된 옵션의 재고 행 (수량 0) — "옵션마다 재고 행 1개" 를 V5 이전 데이터에도 맞춘다
--    삭제된 옵션도 포함한다 (FK 대상이 되는 모든 옵션에 같은 규칙)
-- ---------------------------------------------------------------------
INSERT INTO inventory (sku_id, quantity)
SELECT sku_id, 0
  FROM product_sku;
