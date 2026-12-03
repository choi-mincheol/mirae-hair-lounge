# product — 상품 (공통 정보)

## 개요
| 항목 | 내용 |
|---|---|
| 한글명 | 상품 (공통 정보) |
| 스키마 | `mirae` |
| 마이그레이션 | `V3__create_product_and_category.sql` (T03-01, 2026-12-03) |
| 관련 기능 | F-PRD-02~06 — `docs/menus/M03-product.md` (0장 상품 구조) |
| 구조 | **상품 + 옵션 2단** — 이 테이블은 옵션들이 함께 쓰는 정보만. 가격·안전재고·판매 상태·재고는 옵션 [`product_sku`](product_sku.md) |
| Java | T03-02 에서 추가 |
| 삭제 정책 | 논리 삭제 (`is_deleted`) — 옵션도 함께 논리 삭제. 상품코드는 재사용하지 않는다 |
| 앱 규칙 | 삭제되지 않은 상품은 삭제되지 않은 옵션을 1개 이상 가진다 / 기본 옵션(옵션명 NULL)이 있으면 유일한 옵션 / 상품코드는 등록 후 변경 불가 |

## 컬럼 명세
| # | 컬럼 | 타입 | NULL | 기본값 | 설명 |
|---|---|---|:-:|---|---|
| 1 | `product_id` | BIGINT | N | IDENTITY (ALWAYS) | 상품 ID (PK) |
| 2 | `product_code` | VARCHAR(16) | N | | 상품코드 — 미입력 시 `{카테고리코드}-{4자리}` 자동 채번, 직접 입력 가능 (16자: 옵션 코드 `-01` 이 붙어도 20자 이내) |
| 3 | `category_id` | BIGINT | N | | 카테고리 (FK) |
| 4 | `product_name` | VARCHAR(100) | N | | 상품명 |
| 5 | `brand` | VARCHAR(50) | Y | | 브랜드/제조사 |
| 6 | `spec` | VARCHAR(50) | Y | | 공통 규격·용량 (옵션마다 다르면 옵션명에) |
| 7 | `unit` | VARCHAR(10) | N | `'EA'` | 재고·판매 단위: `EA`, `BOTTLE`, `BOX`, `SET` (모든 옵션 공통) |
| 8 | `memo` | VARCHAR(500) | Y | | 메모 |
| 9 | `last_sku_seq` | INTEGER | N | `0` | 옵션 코드 순번 마지막 번호 (T03-02 에서 사용) |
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
| `pk_product` | PK | `product_id` |
| `uk_product_code` | UNIQUE | `product_code` (삭제된 상품 포함 — 재사용 금지) |
| `fk_product_category` | FK | `category_id` → `product_category` (상품이 있으면 카테고리 삭제 불가) |
| `ck_product_code` | CHECK | `product_code ~ '^[A-Z0-9-]{3,16}$'` |
| `ck_product_name` | CHECK | `btrim(product_name) <> ''` |
| `ck_product_unit` | CHECK | `unit IN ('EA', 'BOTTLE', 'BOX', 'SET')` |
| `ck_product_last_sku_seq` | CHECK | `last_sku_seq >= 0` |
| `ck_product_deleted` | CHECK | `NOT is_deleted OR deleted_at IS NOT NULL` |

## 인덱스
| 이름 | 컬럼 | 용도 |
|---|---|---|
| `pk_product` | (`product_id`) | PK |
| `uk_product_code` | (`product_code`) | 코드 조회, 중복 방지 |
| `idx_product_category` | (`category_id`) WHERE `is_deleted = FALSE` | 카테고리 필터 (부분 인덱스) |
| `idx_product_name` | (`product_name`) | 이름 정렬/접두 검색 |

## 권한
| 계정 | 권한 |
|---|---|
| `mirae_owner` | 소유자 (DDL) |
| `mirae_app` | SELECT, INSERT, UPDATE, DELETE (V1 기본 권한) |

## DDL
```sql
CREATE TABLE product (
    product_id   BIGINT       GENERATED ALWAYS AS IDENTITY,
    product_code VARCHAR(16)  NOT NULL,
    category_id  BIGINT       NOT NULL,
    product_name VARCHAR(100) NOT NULL,
    brand        VARCHAR(50),
    spec         VARCHAR(50),
    unit         VARCHAR(10)  NOT NULL DEFAULT 'EA',
    memo         VARCHAR(500),
    last_sku_seq INTEGER      NOT NULL DEFAULT 0,
    is_deleted   BOOLEAN      NOT NULL DEFAULT FALSE,
    deleted_at   TIMESTAMPTZ,
    deleted_by   BIGINT,
    created_at   TIMESTAMPTZ  NOT NULL DEFAULT now(),
    created_by   BIGINT,
    updated_at   TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_by   BIGINT,
    CONSTRAINT pk_product PRIMARY KEY (product_id),
    CONSTRAINT uk_product_code UNIQUE (product_code),
    CONSTRAINT fk_product_category FOREIGN KEY (category_id) REFERENCES product_category (category_id),
    CONSTRAINT ck_product_code CHECK (product_code ~ '^[A-Z0-9-]{3,16}$'),
    CONSTRAINT ck_product_name CHECK (btrim(product_name) <> ''),
    CONSTRAINT ck_product_unit CHECK (unit IN ('EA', 'BOTTLE', 'BOX', 'SET')),
    CONSTRAINT ck_product_last_sku_seq CHECK (last_sku_seq >= 0),
    CONSTRAINT ck_product_deleted CHECK (NOT is_deleted OR deleted_at IS NOT NULL)
);

CREATE INDEX idx_product_category ON product (category_id) WHERE is_deleted = FALSE;
CREATE INDEX idx_product_name ON product (product_name);

COMMENT ON TABLE product IS '상품 (공통 정보). 재고 단위는 옵션 product_sku — 옵션 없는 상품도 기본 옵션 1개';
COMMENT ON COLUMN product.product_id IS '상품 ID';
COMMENT ON COLUMN product.product_code IS '상품코드 (영문 대문자·숫자·하이픈 3~16자, 미입력 시 {카테고리코드}-{4자리} 자동 채번, 재사용 금지)';
COMMENT ON COLUMN product.category_id IS '카테고리 ID';
COMMENT ON COLUMN product.product_name IS '상품명';
COMMENT ON COLUMN product.brand IS '브랜드/제조사';
COMMENT ON COLUMN product.spec IS '공통 규격·용량 (옵션마다 다르면 옵션명에)';
COMMENT ON COLUMN product.unit IS '재고·판매 단위: EA, BOTTLE, BOX, SET (모든 옵션 공통)';
COMMENT ON COLUMN product.memo IS '메모';
COMMENT ON COLUMN product.last_sku_seq IS '옵션 코드 순번(-01, -02 ...) 마지막 번호 (UPDATE ... + 1 RETURNING 으로 원자적 증가)';
COMMENT ON COLUMN product.is_deleted IS '논리 삭제 여부';
COMMENT ON COLUMN product.deleted_at IS '삭제 일시';
COMMENT ON COLUMN product.deleted_by IS '삭제자 user_id';
COMMENT ON COLUMN product.created_at IS '등록 일시';
COMMENT ON COLUMN product.created_by IS '등록자 user_id';
COMMENT ON COLUMN product.updated_at IS '수정 일시 (앱에서 갱신)';
COMMENT ON COLUMN product.updated_by IS '수정자 user_id';
```

## 변경 이력
| 일자 | 내용 | Task |
|---|---|---|
| 2026-12-03 | 최초 생성 (상품 + 옵션 2단 구조의 공통 정보 테이블) | T03-01 |
