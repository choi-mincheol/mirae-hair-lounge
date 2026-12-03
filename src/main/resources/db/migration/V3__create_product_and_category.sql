-- =====================================================================
-- V3: 상품 카테고리 · 상품 · 상품 옵션(SKU) 테이블 + 기본 카테고리 (T03-01, 2026-12-03 승인)
--
-- 설계: docs/08-table-spec.md 4장·5장·5-1장, 테이블 명세·DDL 문서: docs/tables/{product_category, product, product_sku}.md
-- 구조: 상품 + 옵션 2단 (2026-12-03 사용자 결정)
--   - product      = 공통 정보 (카테고리·상품명·브랜드·규격·단위)
--   - product_sku  = 옵션 = 재고 단위 (색상·호수·사이즈별 코드·가격·안전재고·판매 상태)
--   - 옵션이 없는 상품도 기본 옵션 1개(option_name NULL)를 가진다 → 재고·판매는 항상 product_sku 를 가리킨다
-- 실행 계정: mirae_owner (Flyway). 앱 계정(${appUser})의 DML 권한은 V1 의 ALTER DEFAULT PRIVILEGES 로 자동 부여된다.
-- 규칙: 식별자 IDENTITY, 일시 TIMESTAMPTZ(UTC 저장), 코드값 VARCHAR + CHECK (Java enum 이름과 동일), 금액 NUMERIC(12,0)
-- =====================================================================


-- ---------------------------------------------------------------------
-- 1) product_category — 상품 카테고리
--    category_code 는 상품코드 자동 채번 접두어(PRM-0001)라서 등록 후 바꾸지 않는다 (앱 규칙).
--    상품이 하나라도 연결되어 있으면(삭제된 상품 포함) FK 가 실제 삭제를 막는다 → 앱은 409 CATEGORY_IN_USE.
-- ---------------------------------------------------------------------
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
    -- 코드: 영문 대문자 2~5자 (상품코드 접두어)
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


-- ---------------------------------------------------------------------
-- 2) product — 상품 (공통 정보). 가격·안전재고·판매 상태·재고는 옵션(product_sku)이 갖는다.
--    product_code 는 16자 이내 — 옵션 코드(-01)가 붙어도 20자 안에 들어가게.
-- ---------------------------------------------------------------------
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
    -- 카테고리는 물리 삭제되므로 상품이 남아 있으면 삭제를 막는다 (기본 동작 NO ACTION)
    CONSTRAINT fk_product_category FOREIGN KEY (category_id) REFERENCES product_category (category_id),
    CONSTRAINT ck_product_code CHECK (product_code ~ '^[A-Z0-9-]{3,16}$'),
    CONSTRAINT ck_product_name CHECK (btrim(product_name) <> ''),
    CONSTRAINT ck_product_unit CHECK (unit IN ('EA', 'BOTTLE', 'BOX', 'SET')),
    CONSTRAINT ck_product_last_sku_seq CHECK (last_sku_seq >= 0),
    -- 삭제 표시와 삭제 일시는 함께 다닌다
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


-- ---------------------------------------------------------------------
-- 3) product_sku — 상품 옵션 = 재고 단위 (재고·판매·특별 단가가 가리키는 대상)
--    option_name NULL = 기본 옵션 (옵션 없는 상품). sku_code 는 삭제된 옵션 것도 재사용하지 않는다.
-- ---------------------------------------------------------------------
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
    -- 상품은 물리 삭제하지 않으므로 CASCADE 없이 기본 동작
    CONSTRAINT fk_product_sku_product FOREIGN KEY (product_id) REFERENCES product (product_id),
    CONSTRAINT ck_product_sku_code CHECK (sku_code ~ '^[A-Z0-9-]{3,20}$'),
    -- 옵션명: NULL(기본 옵션)이거나, 비어 있지 않고 앞뒤 공백이 없는 글자
    CONSTRAINT ck_product_sku_option_name CHECK (option_name IS NULL OR (option_name <> '' AND option_name = btrim(option_name))),
    CONSTRAINT ck_product_sku_purchase_price CHECK (purchase_price >= 0),
    CONSTRAINT ck_product_sku_sale_price CHECK (sale_price >= 0),
    CONSTRAINT ck_product_sku_safety_stock CHECK (safety_stock BETWEEN 0 AND 99999),
    CONSTRAINT ck_product_sku_status CHECK (status IN ('ON_SALE', 'STOPPED')),
    CONSTRAINT ck_product_sku_deleted CHECK (NOT is_deleted OR deleted_at IS NOT NULL)
);

-- 한 상품 안에서 (삭제되지 않은) 옵션명 중복 금지 — 대소문자 무시(7N/7n), 기본 옵션(NULL)도 하나만. 상품별 옵션 조회에도 쓰인다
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


-- ---------------------------------------------------------------------
-- 4) 기본 카테고리 (docs/menus/M03-product.md 1장, 2026-12-03 승인) — 시스템 생성이라 created_by NULL
-- ---------------------------------------------------------------------
INSERT INTO product_category (category_code, category_name, sort_order) VALUES
    ('PRM', '파마약', 10),
    ('CLR', '염모제', 20),
    ('RMV', '리무버·클리너', 30),
    ('PMD', '파마기기', 40),
    ('DRY', '드라이·아이롱', 50),
    ('SCS', '가위·커트도구', 60),
    ('SUP', '소모품(롯드·캡·호일)', 70),
    ('ETC', '기타', 99);
