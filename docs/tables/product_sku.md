# product_sku — 상품 옵션 (재고 단위)

## 개요
| 항목 | 내용 |
|---|---|
| 한글명 | 상품 옵션 (재고 단위, SKU) — 화면에서는 "옵션" |
| 스키마 | `mirae` |
| 마이그레이션 | `V3__create_product_and_category.sql` (T03-01, 2026-12-03) |
| 관련 기능 | F-PRD-02~06 — `docs/menus/M03-product.md` (0장 상품 구조) |
| 역할 | **재고·판매·특별 단가가 가리키는 실제 재고 단위** (예: OO 염모제의 6N·7N, 가위의 사이즈). 옵션 없는 상품도 기본 옵션 1개(`option_name` NULL) |
| Java | T03-02 에서 추가 |
| 삭제 정책 | 논리 삭제 (`is_deleted`). 옵션 코드는 재사용하지 않는다 |
| 민감 정보 | `purchase_price` 🔒 — ADMIN 만 조회 (일반 사용자 응답에서 제외) |
| 앱 규칙 | 옵션 코드는 등록 후 변경 불가 / 상품코드와 같은 이름 공간처럼 중복 확인 / 마지막 남은 옵션만 삭제 불가 |

## 컬럼 명세
| # | 컬럼 | 타입 | NULL | 기본값 | 설명 |
|---|---|---|:-:|---|---|
| 1 | `sku_id` | BIGINT | N | IDENTITY (ALWAYS) | 옵션 ID (PK) |
| 2 | `product_id` | BIGINT | N | | 상품 (FK) |
| 3 | `sku_code` | VARCHAR(20) | N | | 옵션 코드 — `{상품코드}-{2자리}`(99 초과 시 3자리), 기본 옵션은 상품코드와 같음, 직접 입력 가능 |
| 4 | `option_name` | VARCHAR(50) | Y | | 옵션명 (예: `7N 자연갈색`, `6.0inch`). **NULL = 기본 옵션** |
| 5 | `purchase_price` 🔒 | NUMERIC(12,0) | N | `0` | 매입가 (원, 부가세 포함) — ADMIN 만 조회 |
| 6 | `sale_price` | NUMERIC(12,0) | N | | 기본 판매가 (원, 부가세 포함) |
| 7 | `safety_stock` | INTEGER | N | `0` | 안전재고 (0~99,999) |
| 8 | `status` | VARCHAR(20) | N | `'ON_SALE'` | 판매 상태: `ON_SALE`, `STOPPED` |
| 9 | `sort_order` | INTEGER | N | `0` | 상품 안에서 옵션 표시 순서 |
| 10 | `is_deleted` | BOOLEAN | N | `FALSE` | 논리 삭제 여부 |
| 11 | `deleted_at` | TIMESTAMPTZ | Y | | 삭제 일시 (삭제 시 필수 — `ck_*_deleted`) |
| 12 | `deleted_by` | BIGINT | Y | | 삭제자 user_id (FK 없음) |
| 13 | `created_at` | TIMESTAMPTZ | N | `now()` | 등록 일시 |
| 14 | `created_by` | BIGINT | Y | | 등록자 user_id (시스템 생성 시 NULL, FK 없음) |
| 15 | `updated_at` | TIMESTAMPTZ | N | `now()` | 수정 일시 (앱에서 갱신) |
| 16 | `updated_by` | BIGINT | Y | | 수정자 user_id (FK 없음) |

## 제약조건
| 이름 | 종류 | 내용 |
|---|---|---|
| `pk_product_sku` | PK | `sku_id` |
| `uk_product_sku_code` | UNIQUE | `sku_code` (삭제된 옵션 포함 — 재사용 금지) |
| `fk_product_sku_product` | FK | `product_id` → `product` |
| `ck_product_sku_code` | CHECK | `sku_code ~ '^[A-Z0-9-]{3,20}$'` |
| `ck_product_sku_option_name` | CHECK | `option_name IS NULL OR (option_name <> '' AND option_name = btrim(option_name))` — 빈 문자열·앞뒤 공백 금지 |
| `ck_product_sku_purchase_price` | CHECK | `purchase_price >= 0` |
| `ck_product_sku_sale_price` | CHECK | `sale_price >= 0` |
| `ck_product_sku_safety_stock` | CHECK | `safety_stock BETWEEN 0 AND 99999` |
| `ck_product_sku_status` | CHECK | `status IN ('ON_SALE', 'STOPPED')` |
| `ck_product_sku_deleted` | CHECK | `NOT is_deleted OR deleted_at IS NOT NULL` |

## 인덱스
| 이름 | 컬럼 | 용도 |
|---|---|---|
| `pk_product_sku` | (`sku_id`) | PK |
| `uk_product_sku_code` | (`sku_code`) | 코드 조회, 중복 방지 |
| `uk_product_sku_option` | (`product_id`, `lower(COALESCE(option_name, ''))`) WHERE `is_deleted = FALSE` | 한 상품 안의 옵션명 중복 방지(대소문자 무시, 기본 옵션도 1개), 상품별 옵션 조회 |

## 권한
| 계정 | 권한 |
|---|---|
| `mirae_owner` | 소유자 (DDL) |
| `mirae_app` | SELECT, INSERT, UPDATE, DELETE (V1 기본 권한) |

## DDL
```sql
CREATE TABLE product_sku (
    sku_id         BIGINT        GENERATED ALWAYS AS IDENTITY,
    product_id     BIGINT        NOT NULL,
    sku_code       VARCHAR(20)   NOT NULL,
    option_name    VARCHAR(50),
    purchase_price NUMERIC(12,0) NOT NULL DEFAULT 0,
    sale_price     NUMERIC(12,0) NOT NULL,
    safety_stock   INTEGER       NOT NULL DEFAULT 0,
    status         VARCHAR(20)   NOT NULL DEFAULT 'ON_SALE',
    sort_order     INTEGER       NOT NULL DEFAULT 0,
    is_deleted     BOOLEAN       NOT NULL DEFAULT FALSE,
    deleted_at     TIMESTAMPTZ,
    deleted_by     BIGINT,
    created_at     TIMESTAMPTZ   NOT NULL DEFAULT now(),
    created_by     BIGINT,
    updated_at     TIMESTAMPTZ   NOT NULL DEFAULT now(),
    updated_by     BIGINT,
    CONSTRAINT pk_product_sku PRIMARY KEY (sku_id),
    CONSTRAINT uk_product_sku_code UNIQUE (sku_code),
    CONSTRAINT fk_product_sku_product FOREIGN KEY (product_id) REFERENCES product (product_id),
    CONSTRAINT ck_product_sku_code CHECK (sku_code ~ '^[A-Z0-9-]{3,20}$'),
    CONSTRAINT ck_product_sku_option_name CHECK (option_name IS NULL OR (option_name <> '' AND option_name = btrim(option_name))),
    CONSTRAINT ck_product_sku_purchase_price CHECK (purchase_price >= 0),
    CONSTRAINT ck_product_sku_sale_price CHECK (sale_price >= 0),
    CONSTRAINT ck_product_sku_safety_stock CHECK (safety_stock BETWEEN 0 AND 99999),
    CONSTRAINT ck_product_sku_status CHECK (status IN ('ON_SALE', 'STOPPED')),
    CONSTRAINT ck_product_sku_deleted CHECK (NOT is_deleted OR deleted_at IS NOT NULL)
);

CREATE UNIQUE INDEX uk_product_sku_option ON product_sku (product_id, lower(COALESCE(option_name, ''))) WHERE is_deleted = FALSE;

COMMENT ON TABLE product_sku IS '상품 옵션 = 재고 단위 (색상·호수·사이즈). 재고·판매·특별 단가가 가리키는 대상';
COMMENT ON COLUMN product_sku.sku_id IS '옵션 ID';
COMMENT ON COLUMN product_sku.product_id IS '상품 ID';
COMMENT ON COLUMN product_sku.sku_code IS '옵션 코드 ({상품코드}-{2자리}, 기본 옵션은 상품코드와 같음, 직접 입력 가능, 재사용 금지)';
COMMENT ON COLUMN product_sku.option_name IS '옵션명 (예: 7N 자연갈색, 6.0inch). NULL = 기본 옵션 (옵션 없는 상품)';
COMMENT ON COLUMN product_sku.purchase_price IS '매입가 (원, 부가세 포함) — ADMIN 만 조회';
COMMENT ON COLUMN product_sku.sale_price IS '기본 판매가 (원, 부가세 포함)';
COMMENT ON COLUMN product_sku.safety_stock IS '안전재고 (현재고가 이보다 적으면 부족 알림)';
COMMENT ON COLUMN product_sku.status IS '판매 상태: ON_SALE, STOPPED (STOPPED 는 판매 등록 자동완성에서 제외)';
COMMENT ON COLUMN product_sku.sort_order IS '상품 안에서 옵션 표시 순서';
COMMENT ON COLUMN product_sku.is_deleted IS '논리 삭제 여부';
COMMENT ON COLUMN product_sku.deleted_at IS '삭제 일시';
COMMENT ON COLUMN product_sku.deleted_by IS '삭제자 user_id';
COMMENT ON COLUMN product_sku.created_at IS '등록 일시';
COMMENT ON COLUMN product_sku.created_by IS '등록자 user_id';
COMMENT ON COLUMN product_sku.updated_at IS '수정 일시 (앱에서 갱신)';
COMMENT ON COLUMN product_sku.updated_by IS '수정자 user_id';
```

## 변경 이력
| 일자 | 내용 | Task |
|---|---|---|
| 2026-12-03 | 최초 생성 (상품 + 옵션 2단 구조 — 사용자 결정: 색상·호수별 재고) | T03-01 |
