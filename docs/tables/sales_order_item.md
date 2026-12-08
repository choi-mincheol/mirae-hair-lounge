# sales_order_item — 판매 품목

## 개요
| 항목 | 내용 |
|---|---|
| 한글명 | 판매 품목 |
| 스키마 | `mirae` |
| 마이그레이션 | `V6__create_sales_order.sql` (T06-01, 2026-12-08) |
| 관련 기능 | F-SAL-01·03·06 — `docs/menus/M05-sales.md` |
| 역할 | 판매의 품목(옵션 단위). 판매 시점의 옵션 코드·상품명·옵션명·규격·단위를 **스냅샷**으로 저장 → 상품을 고쳐도 과거 판매·거래명세서는 그대로 |
| Java | `domain/sales` (T06-01) |
| 같은 옵션 | 한 판매에 한 줄만 — 앱이 같은 옵션·같은 단가의 줄을 수량 합산해 저장 (단가가 다르면 400) |
| 단가 | `base_price` = 옵션 판매가(등록 시점), `unit_price` = 실제 단가(직접 입력 가능). 둘이 다르면 직접 변경 — 감사 로그(T08-01) 전까지 애플리케이션 로그에 기록 |
| 삭제 정책 | 판매(DRAFT) 삭제 시 함께 삭제 (`ON DELETE CASCADE`) |

## 컬럼 명세
| # | 컬럼 | 타입 | NULL | 기본값 | 설명 |
|---|---|---|:-:|---|---|
| 1 | `item_id` | BIGINT | N | IDENTITY | 품목 ID (PK) |
| 2 | `order_id` | BIGINT | N | | 판매 (FK → `sales_order`, CASCADE) |
| 3 | `line_no` | SMALLINT | N | | 행 번호 1~100 (화면 순서) |
| 4 | `sku_id` | BIGINT | N | | 옵션 (FK → `product_sku`) |
| 5 | `sku_code_snapshot` | VARCHAR(20) | N | | 판매 시점 옵션 코드 |
| 6 | `product_name_snapshot` | VARCHAR(100) | N | | 판매 시점 상품명 |
| 7 | `option_name_snapshot` | VARCHAR(50) | Y | | 판매 시점 옵션명 (기본 옵션이면 NULL) |
| 8 | `spec_snapshot` | VARCHAR(50) | Y | | 판매 시점 규격 |
| 9 | `unit_snapshot` | VARCHAR(10) | N | | 판매 시점 단위 (`EA`, `BOTTLE`, `BOX`, `SET`) |
| 10 | `quantity` | INTEGER | N | | 수량 1~99,999 |
| 11 | `base_price` | NUMERIC(12,0) | N | | 적용 기준가 (옵션 판매가) |
| 12 | `unit_price` | NUMERIC(12,0) | N | | 실제 판매 단가 (부가세 포함) |
| 13 | `amount` | NUMERIC(12,0) | N | | 금액 = 수량 × 단가 |

## 제약조건
| 이름 | 종류 | 내용 |
|---|---|---|
| `pk_sales_order_item` | PK | `item_id` |
| `uk_sales_order_item_line` | UNIQUE | (`order_id`, `line_no`) |
| `uk_sales_order_item_sku` | UNIQUE | (`order_id`, `sku_id`) — 같은 판매에 같은 옵션 한 줄 |
| `fk_sales_order_item_order` | FK | `order_id` → `sales_order` **ON DELETE CASCADE** |
| `fk_sales_order_item_sku` | FK | `sku_id` → `product_sku` |
| `ck_sales_order_item_line_no` | CHECK | 1~100 |
| `ck_sales_order_item_quantity` | CHECK | 1~99,999 |
| `ck_sales_order_item_base_price` · `_unit_price` | CHECK | 각각 `>= 0` |
| `ck_sales_order_item_amount` | CHECK | `amount = quantity * unit_price` |

## 인덱스
| 이름 | 컬럼 | 용도 |
|---|---|---|
| `pk_sales_order_item` | (`item_id`) | PK |
| `uk_sales_order_item_line` | (`order_id`, `line_no`) | 판매별 품목 순서 조회 |
| `uk_sales_order_item_sku` | (`order_id`, `sku_id`) | 중복 옵션 방지 |
| `idx_sales_order_item_sku` | (`sku_id`) | 옵션별 판매 집계 (상품별은 `product_sku` 조인) |

## 권한
| 계정 | 권한 |
|---|---|
| `mirae_owner` | 소유자 (DDL) |
| `mirae_app` | SELECT, INSERT, UPDATE, DELETE (V1 기본 권한) |

## DDL
```sql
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
```

## 변경 이력
| 일자 | 내용 | Task |
|---|---|---|
| 2026-12-08 | 최초 생성 | T06-01 |
