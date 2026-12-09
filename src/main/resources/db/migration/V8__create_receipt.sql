-- =====================================================================
-- V8: 수금 테이블 + 감사 로그 대상 종류에 수금 추가 (T09-01, 2026-12-09 승인)
--
-- 설계: docs/08-table-spec.md 14장, 테이블 명세·DDL 문서: docs/tables/receipt.md, 기능: docs/menus/M08-receivable.md
-- 원칙
--   - 결제 연동 없이 "받은 돈"만 기록한다. 계좌번호 등 금융정보는 저장하지 않는다 (방법 구분만)
--   - 미수금은 저장하지 않고 계산한다: 확정 판매 합계 - 수금 합계 (거래처 단위 잔액, 판매 건과 1:1 매칭하지 않음)
--   - 잘못 입력한 수금은 관리자가 논리 삭제(is_deleted) 후 다시 등록한다 — 수정 기능 없음 (기록이 섞이지 않게)
-- 실행 계정: mirae_owner (Flyway). 앱 계정(${appUser})의 DML 권한은 V1 의 ALTER DEFAULT PRIVILEGES 로 자동 부여된다.
--   수금은 논리 삭제(UPDATE)가 필요하므로 UPDATE 권한을 회수하지 않는다. 변경 이력은 감사 로그(RECEIPT)로 남긴다.
-- =====================================================================


-- ---------------------------------------------------------------------
-- 1) receipt — 수금
-- ---------------------------------------------------------------------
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

-- 거래처별 수금·미수금 계산 (삭제되지 않은 수금만)
CREATE INDEX idx_receipt_customer_date ON receipt (customer_id, receipt_date DESC) WHERE is_deleted = FALSE;
-- 수금 내역 기간 조회 (전체 거래처)
CREATE INDEX idx_receipt_date ON receipt (receipt_date) WHERE is_deleted = FALSE;

COMMENT ON TABLE receipt IS '수금 (받은 돈 기록, 결제 연동 없음). 미수금 = 확정 판매 합계 - 수금 합계. 정정은 논리 삭제 후 재등록';
COMMENT ON COLUMN receipt.receipt_id IS '수금 ID';
COMMENT ON COLUMN receipt.customer_id IS '거래처 ID';
COMMENT ON COLUMN receipt.receipt_date IS '수금일';
COMMENT ON COLUMN receipt.amount IS '수금액 (원, 0 보다 큼)';
COMMENT ON COLUMN receipt.method IS '수금 방법: CASH(현금), TRANSFER(계좌이체), CARD(카드), ETC(기타) — 계좌번호 등 금융정보는 저장하지 않음';
COMMENT ON COLUMN receipt.memo IS '메모 (금융정보 입력 금지)';
COMMENT ON COLUMN receipt.is_deleted IS '논리 삭제 여부 (잘못 입력한 수금 정정)';
COMMENT ON COLUMN receipt.deleted_at IS '삭제 일시';
COMMENT ON COLUMN receipt.deleted_by IS '삭제자 user_id';
COMMENT ON COLUMN receipt.created_at IS '등록 일시';
COMMENT ON COLUMN receipt.created_by IS '등록자 user_id';
COMMENT ON COLUMN receipt.updated_at IS '수정 일시 (삭제 시 갱신)';
COMMENT ON COLUMN receipt.updated_by IS '수정자 user_id';


-- ---------------------------------------------------------------------
-- 2) audit_log — 대상 종류에 RECEIPT(수금) 추가
--    기존 행·권한(수정·삭제 불가)은 그대로. 제약을 바꾸는 동안 기존 행도 새 제약으로 다시 검사된다.
-- ---------------------------------------------------------------------
ALTER TABLE audit_log DROP CONSTRAINT ck_audit_log_target_type;
ALTER TABLE audit_log ADD CONSTRAINT ck_audit_log_target_type
    CHECK (target_type IN ('USER', 'CUSTOMER', 'SALES_ORDER', 'PRODUCT_CATEGORY', 'PRODUCT', 'PRODUCT_SKU',
                           'INVENTORY', 'AUDIT_LOG', 'LOGIN_HISTORY', 'RECEIPT'));

COMMENT ON COLUMN audit_log.target_type IS '대상 종류: USER, CUSTOMER, SALES_ORDER, PRODUCT_CATEGORY, PRODUCT, PRODUCT_SKU, INVENTORY, AUDIT_LOG, LOGIN_HISTORY, RECEIPT';
