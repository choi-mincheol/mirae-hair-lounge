-- =====================================================================
-- V6: 문서번호 채번 · 판매 · 판매 품목 테이블 (T06-01, 2026-12-08 승인)
--
-- 설계: docs/08-table-spec.md 9~11장, 테이블 명세·DDL 문서: docs/tables/{doc_sequence, sales_order, sales_order_item}.md
-- 원칙 (docs/menus/M05-sales.md 1·3장)
--   - 상태 전이 DRAFT(임시 저장) → CONFIRMED(확정, 재고 차감) → CANCELED(취소, 재고 복원). DRAFT 만 수정·물리 삭제
--   - 금액·합계·공급가액·세액은 서버가 계산한다 (단가 = 부가세 포함, 공급가액 = round(합계 / 1.1), 세액 = 합계 - 공급가액)
--   - 품목은 판매 시점의 상품 정보를 스냅샷으로 저장 → 상품을 고쳐도 과거 판매·거래명세서는 바뀌지 않는다
-- 실행 계정: mirae_owner (Flyway). 앱 계정(${appUser})의 DML 권한은 V1 의 ALTER DEFAULT PRIVILEGES 로 자동 부여된다.
--   판매는 DRAFT 삭제가 있으므로 재고 원장과 달리 UPDATE·DELETE 권한을 회수하지 않는다.
-- =====================================================================


-- ---------------------------------------------------------------------
-- 1) doc_sequence — 문서번호 채번 (일자별로 1부터 다시 시작)
--    채번은 INSERT ... ON CONFLICT DO UPDATE ... RETURNING 한 문장 → 동시 요청에도 번호가 겹치지 않는다.
-- ---------------------------------------------------------------------
CREATE TABLE doc_sequence (
    seq_type   VARCHAR(20) NOT NULL,
    seq_date   DATE        NOT NULL,
    last_value INTEGER     NOT NULL,
    CONSTRAINT pk_doc_sequence PRIMARY KEY (seq_type, seq_date),
    CONSTRAINT ck_doc_sequence_seq_type CHECK (seq_type IN ('SALES_ORDER')),
    CONSTRAINT ck_doc_sequence_last_value CHECK (last_value >= 1)
);

COMMENT ON TABLE doc_sequence IS '문서번호 채번 (문서 종류 + 일자별 마지막 번호). 채번은 upsert 한 문장으로 원자적 처리';
COMMENT ON COLUMN doc_sequence.seq_type IS '문서 종류: SALES_ORDER(판매) — 수금 등은 추가 시 CHECK 확장';
COMMENT ON COLUMN doc_sequence.seq_date IS '기준 일자 (판매는 판매일)';
COMMENT ON COLUMN doc_sequence.last_value IS '마지막 발급 번호';


-- ---------------------------------------------------------------------
-- 2) sales_order — 판매
--    판매번호 SO-yyyyMMdd-0001 (판매일 기준 채번, 하루 9,999건을 넘으면 자릿수가 늘어난다).
--    created_by = 등록자 (일반 사용자의 취소 권한 판단 기준, T06-03).
-- ---------------------------------------------------------------------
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


-- ---------------------------------------------------------------------
-- 3) sales_order_item — 판매 품목 (판매 시점 상품 정보 스냅샷)
--    같은 판매에 같은 옵션은 한 줄만 (앱이 수량을 합산해 저장). 판매(DRAFT)를 지우면 품목도 함께 지워진다.
--    공통 감사 컬럼은 두지 않는다 (상위 sales_order 와 생명주기가 같음).
-- ---------------------------------------------------------------------
CREATE TABLE sales_order_item (
    item_id               BIGINT        GENERATED ALWAYS AS IDENTITY,
    order_id              BIGINT        NOT NULL,
    line_no               SMALLINT      NOT NULL,
    sku_id                BIGINT        NOT NULL,
    sku_code_snapshot     VARCHAR(20)   NOT NULL,
    product_name_snapshot VARCHAR(100)  NOT NULL,
    option_name_snapshot  VARCHAR(50),
    spec_snapshot         VARCHAR(50),
    unit_snapshot         VARCHAR(10)   NOT NULL,
    quantity              INTEGER       NOT NULL,
    base_price            NUMERIC(12,0) NOT NULL,
    unit_price            NUMERIC(12,0) NOT NULL,
    amount                NUMERIC(12,0) NOT NULL,
    CONSTRAINT pk_sales_order_item PRIMARY KEY (item_id),
    CONSTRAINT uk_sales_order_item_line UNIQUE (order_id, line_no),
    CONSTRAINT uk_sales_order_item_sku UNIQUE (order_id, sku_id),
    CONSTRAINT fk_sales_order_item_order FOREIGN KEY (order_id) REFERENCES sales_order (order_id) ON DELETE CASCADE,
    -- 옵션은 물리 삭제하지 않으므로 CASCADE 없이 기본 동작
    CONSTRAINT fk_sales_order_item_sku FOREIGN KEY (sku_id) REFERENCES product_sku (sku_id),
    CONSTRAINT ck_sales_order_item_line_no CHECK (line_no BETWEEN 1 AND 100),
    CONSTRAINT ck_sales_order_item_quantity CHECK (quantity BETWEEN 1 AND 99999),
    CONSTRAINT ck_sales_order_item_base_price CHECK (base_price >= 0),
    CONSTRAINT ck_sales_order_item_unit_price CHECK (unit_price >= 0),
    CONSTRAINT ck_sales_order_item_amount CHECK (amount = quantity * unit_price)
);

CREATE INDEX idx_sales_order_item_sku ON sales_order_item (sku_id);

COMMENT ON TABLE sales_order_item IS '판매 품목. 판매 시점 상품 정보 스냅샷 — 상품을 고쳐도 과거 판매·명세서는 그대로';
COMMENT ON COLUMN sales_order_item.item_id IS '품목 ID';
COMMENT ON COLUMN sales_order_item.order_id IS '판매 ID (판매 삭제 시 함께 삭제)';
COMMENT ON COLUMN sales_order_item.line_no IS '행 번호 1~100 (화면 순서)';
COMMENT ON COLUMN sales_order_item.sku_id IS '옵션 ID (같은 판매에 같은 옵션 한 줄만)';
COMMENT ON COLUMN sales_order_item.sku_code_snapshot IS '판매 시점 옵션 코드';
COMMENT ON COLUMN sales_order_item.product_name_snapshot IS '판매 시점 상품명';
COMMENT ON COLUMN sales_order_item.option_name_snapshot IS '판매 시점 옵션명 (기본 옵션이면 NULL)';
COMMENT ON COLUMN sales_order_item.spec_snapshot IS '판매 시점 규격';
COMMENT ON COLUMN sales_order_item.unit_snapshot IS '판매 시점 단위 (EA, BOTTLE, BOX, SET)';
COMMENT ON COLUMN sales_order_item.quantity IS '수량 1~99,999';
COMMENT ON COLUMN sales_order_item.base_price IS '적용 기준가 (옵션 판매가) — 단가 직접 변경 추적용';
COMMENT ON COLUMN sales_order_item.unit_price IS '실제 판매 단가 (부가세 포함)';
COMMENT ON COLUMN sales_order_item.amount IS '금액 = 수량 × 단가';
