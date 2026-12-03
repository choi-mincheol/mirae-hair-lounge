# product_category — 상품 카테고리

## 개요
| 항목 | 내용 |
|---|---|
| 한글명 | 상품 카테고리 |
| 스키마 | `mirae` |
| 마이그레이션 | `V3__create_product_and_category.sql` (T03-01, 2026-12-03) |
| 관련 기능 | F-PRD-01 (카테고리 관리) — `docs/menus/M03-product.md` |
| Java | Mapper `domain/product/mapper/ProductCategoryMapper` (조회 결과는 `dto/ProductCategoryResponse` record 로 바로 매핑), 서비스 `ProductCategoryQueryService`·`ProductCategoryCommandService` |
| 삭제 정책 | **실제 삭제** — 연결된 상품(삭제된 상품 포함)이 없을 때만. 숨기려면 `is_active = FALSE` |
| 변경 불가 | `category_code` — 상품코드 접두어라 등록 후 바꾸지 않는다 (앱 규칙) |
| 초기 데이터 | 기본 카테고리 8개 (PRM 파마약 ~ ETC 기타) |

## 컬럼 명세
| # | 컬럼 | 타입 | NULL | 기본값 | 설명 |
|---|---|---|:-:|---|---|
| 1 | `category_id` | BIGINT | N | IDENTITY (ALWAYS) | 카테고리 ID (PK) |
| 2 | `category_code` | VARCHAR(5) | N | | 카테고리 코드 = 상품코드 접두어 (영문 대문자 2~5자, 유일) |
| 3 | `category_name` | VARCHAR(50) | N | | 카테고리명 (유일, 공백만은 불가) |
| 4 | `sort_order` | INTEGER | N | `0` | 화면 정렬 순서 |
| 5 | `is_active` | BOOLEAN | N | `TRUE` | 사용 여부 (미사용 시 상품 등록 선택지에서 제외) |
| 6 | `last_product_seq` | INTEGER | N | `0` | 상품코드 자동 채번 마지막 번호 (T03-02 에서 사용) |
| 7 | `created_at` | TIMESTAMPTZ | N | `now()` | 등록 일시 |
| 8 | `created_by` | BIGINT | Y | | 등록자 user_id (시스템 생성 시 NULL, FK 없음) |
| 9 | `updated_at` | TIMESTAMPTZ | N | `now()` | 수정 일시 (앱에서 갱신) |
| 10 | `updated_by` | BIGINT | Y | | 수정자 user_id (FK 없음) |

## 제약조건
| 이름 | 종류 | 내용 |
|---|---|---|
| `pk_product_category` | PK | `category_id` |
| `uk_product_category_code` | UNIQUE | `category_code` — 앱은 사전 확인 + 동시 등록 시 409 `CATEGORY_CODE_DUPLICATED` |
| `uk_product_category_name` | UNIQUE | `category_name` — 409 `CATEGORY_NAME_DUPLICATED` |
| `ck_product_category_code` | CHECK | `category_code ~ '^[A-Z]{2,5}$'` |
| `ck_product_category_name` | CHECK | `btrim(category_name) <> ''` |
| `ck_product_category_last_product_seq` | CHECK | `last_product_seq >= 0` |
| (참조됨) `fk_product_category` | FK | `product.category_id` → 상품이 있으면 삭제 불가 → 409 `CATEGORY_IN_USE` |

## 인덱스
| 이름 | 컬럼 | 용도 |
|---|---|---|
| `pk_product_category` | (`category_id`) | PK |
| `uk_product_category_code` | (`category_code`) | 코드 중복 방지 |
| `uk_product_category_name` | (`category_name`) | 이름 중복 방지 |

## 권한
| 계정 | 권한 |
|---|---|
| `mirae_owner` | 소유자 (DDL) |
| `mirae_app` | SELECT, INSERT, UPDATE, DELETE (V1 기본 권한) |

## DDL
```sql
CREATE TABLE product_category (
    category_id      BIGINT      GENERATED ALWAYS AS IDENTITY,
    category_code    VARCHAR(5)  NOT NULL,
    category_name    VARCHAR(50) NOT NULL,
    sort_order       INTEGER     NOT NULL DEFAULT 0,
    is_active        BOOLEAN     NOT NULL DEFAULT TRUE,
    last_product_seq INTEGER     NOT NULL DEFAULT 0,
    created_at       TIMESTAMPTZ NOT NULL DEFAULT now(),
    created_by       BIGINT,
    updated_at       TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_by       BIGINT,
    CONSTRAINT pk_product_category PRIMARY KEY (category_id),
    CONSTRAINT uk_product_category_code UNIQUE (category_code),
    CONSTRAINT uk_product_category_name UNIQUE (category_name),
    CONSTRAINT ck_product_category_code CHECK (category_code ~ '^[A-Z]{2,5}$'),
    CONSTRAINT ck_product_category_name CHECK (btrim(category_name) <> ''),
    CONSTRAINT ck_product_category_last_product_seq CHECK (last_product_seq >= 0)
);

COMMENT ON TABLE product_category IS '상품 카테고리. category_code 는 상품코드 자동 채번 접두어 (등록 후 변경 불가)';
COMMENT ON COLUMN product_category.category_id IS '카테고리 ID';
COMMENT ON COLUMN product_category.category_code IS '카테고리 코드 = 상품코드 접두어 (영문 대문자 2~5자, 예: PRM)';
COMMENT ON COLUMN product_category.category_name IS '카테고리명 (유일)';
COMMENT ON COLUMN product_category.sort_order IS '화면 정렬 순서 (작을수록 앞)';
COMMENT ON COLUMN product_category.is_active IS '사용 여부 (미사용 시 상품 등록 선택지에서 제외)';
COMMENT ON COLUMN product_category.last_product_seq IS '상품코드 자동 채번 마지막 번호 (UPDATE ... + 1 RETURNING 으로 원자적 증가)';
COMMENT ON COLUMN product_category.created_at IS '등록 일시';
COMMENT ON COLUMN product_category.created_by IS '등록자 user_id (시스템 생성 시 NULL)';
COMMENT ON COLUMN product_category.updated_at IS '수정 일시 (앱에서 갱신)';
COMMENT ON COLUMN product_category.updated_by IS '수정자 user_id';

-- 기본 카테고리 (V3 초기 데이터)
INSERT INTO product_category (category_code, category_name, sort_order) VALUES
    ('PRM', '파마약', 10),
    ('CLR', '염모제', 20),
    ('RMV', '리무버·클리너', 30),
    ('PMD', '파마기기', 40),
    ('DRY', '드라이·아이롱', 50),
    ('SCS', '가위·커트도구', 60),
    ('SUP', '소모품(롯드·캡·호일)', 70),
    ('ETC', '기타', 99);
```

## 변경 이력
| 일자 | 내용 | Task |
|---|---|---|
| 2026-12-03 | 최초 생성 + 기본 카테고리 8개 | T03-01 |
