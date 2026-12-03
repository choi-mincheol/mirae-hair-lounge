-- =====================================================================
-- V4: 거래처(미용실) 테이블 + 거래처 코드 채번 시퀀스 (T04-01, 2026-12-03 승인)
--
-- 설계: docs/08-table-spec.md 6장, 테이블 명세·DDL 문서: docs/tables/customer.md, 기능: docs/menus/M04-customer.md
-- 개인정보 최소 수집 (ISMS P-1): 상호·대표자명·대표자 휴대폰·매장 전화·사업자번호·주소·지역·메모만 둔다.
--   주민등록번호·계좌번호·생년월일 등은 칼럼 자체를 만들지 않는다.
-- 대표자 휴대폰(개인정보)과 매장 전화(사업장 정보)를 나눠, 매장 전화를 주 연락처로 쓰도록 유도한다.
-- 전화·사업자번호·우편번호는 숫자만 저장한다 (하이픈은 화면 표시용 — 앱이 입력에서 제거).
-- 실행 계정: mirae_owner (Flyway). 앱 계정(${appUser})의 테이블 DML·시퀀스 USAGE 권한은 V1 의 ALTER DEFAULT PRIVILEGES 로 자동 부여된다.
-- =====================================================================


-- ---------------------------------------------------------------------
-- 1) customer_code_seq — 거래처 코드 번호 (C-0001 의 0001)
--    nextval 은 동시 요청에도 겹치지 않는다. 등록이 롤백되면 그 번호는 비어 다시 쓰이지 않는다 (코드 재사용 금지와 같은 방향).
-- ---------------------------------------------------------------------
CREATE SEQUENCE customer_code_seq START WITH 1 INCREMENT BY 1 NO CYCLE;

COMMENT ON SEQUENCE customer_code_seq IS '거래처 코드 채번 번호 (C- 뒤 숫자, 4자리 미만은 0 채움)';


-- ---------------------------------------------------------------------
-- 2) customer — 거래처(미용실)
--    논리 삭제(is_deleted). 거래처 코드는 삭제된 거래처 것도 다시 쓰지 않는다 (uk_customer_code 가 전체 행 대상).
--    사업자번호는 삭제되지 않은 거래처끼리만 겹치지 않으면 된다 (부분 유일 인덱스 — 폐업 후 재등록 등).
-- ---------------------------------------------------------------------
CREATE TABLE customer (
    customer_id    BIGINT        GENERATED ALWAYS AS IDENTITY,
    customer_code  VARCHAR(10)   NOT NULL,
    salon_name     VARCHAR(100)  NOT NULL,
    owner_name     VARCHAR(50),
    owner_phone    VARCHAR(11),
    salon_tel      VARCHAR(11),
    business_no    VARCHAR(10),
    zip_code       VARCHAR(5),
    address        VARCHAR(200),
    address_detail VARCHAR(100),
    region         VARCHAR(30),
    status         VARCHAR(20)   NOT NULL DEFAULT 'ACTIVE',
    memo           VARCHAR(1000),
    is_deleted     BOOLEAN       NOT NULL DEFAULT FALSE,
    deleted_at     TIMESTAMPTZ,
    deleted_by     BIGINT,
    created_at     TIMESTAMPTZ   NOT NULL DEFAULT now(),
    created_by     BIGINT,
    updated_at     TIMESTAMPTZ   NOT NULL DEFAULT now(),
    updated_by     BIGINT,
    CONSTRAINT pk_customer PRIMARY KEY (customer_id),
    CONSTRAINT uk_customer_code UNIQUE (customer_code),
    -- 코드: C- + 숫자 4~8자리 (VARCHAR(10) 안)
    CONSTRAINT ck_customer_code CHECK (customer_code ~ '^C-[0-9]{4,8}$'),
    CONSTRAINT ck_customer_salon_name CHECK (btrim(salon_name) <> ''),
    -- 휴대폰: 01X + 7~8자리 숫자 (숫자만 저장)
    CONSTRAINT ck_customer_owner_phone CHECK (owner_phone ~ '^01[0-9]{8,9}$'),
    -- 매장 전화: 0 으로 시작하는 9~11자리 숫자 (02-123-4567 ~ 0505-123-4567)
    CONSTRAINT ck_customer_salon_tel CHECK (salon_tel ~ '^0[0-9]{8,10}$'),
    CONSTRAINT ck_customer_business_no CHECK (business_no ~ '^[0-9]{10}$'),
    CONSTRAINT ck_customer_zip_code CHECK (zip_code ~ '^[0-9]{5}$'),
    CONSTRAINT ck_customer_status CHECK (status IN ('ACTIVE', 'INACTIVE')),
    -- 삭제 표시와 삭제 일시는 함께 다닌다
    CONSTRAINT ck_customer_deleted CHECK (NOT is_deleted OR deleted_at IS NOT NULL)
);

-- 사업자번호 중복 방지 — 값이 있고 삭제되지 않은 거래처끼리만 (BUSINESS_NO_DUPLICATED 의 근거)
CREATE UNIQUE INDEX uk_customer_business_no ON customer (business_no) WHERE business_no IS NOT NULL AND is_deleted = FALSE;
-- 상호 검색·정렬
CREATE INDEX idx_customer_salon_name ON customer (salon_name);
-- 지역·상태 필터 (영업 동선)
CREATE INDEX idx_customer_region_status ON customer (region, status) WHERE is_deleted = FALSE;

COMMENT ON TABLE customer IS '거래처(미용실). 개인정보 최소 수집 (ISMS P-1) — 대표자명·휴대폰은 목록·로그에서 마스킹';
COMMENT ON COLUMN customer.customer_id IS '거래처 ID';
COMMENT ON COLUMN customer.customer_code IS '거래처 코드 C-0001 (customer_code_seq 로 자동 채번, 재사용 금지)';
COMMENT ON COLUMN customer.salon_name IS '상호(미용실명)';
COMMENT ON COLUMN customer.owner_name IS '대표자명 (개인정보 — 목록 마스킹 김*희)';
COMMENT ON COLUMN customer.owner_phone IS '대표자 휴대폰 (개인정보, 숫자만 — 목록·상세·로그 마스킹 010-****-5678, 원문 조회는 기록)';
COMMENT ON COLUMN customer.salon_tel IS '매장 전화 (사업장 정보, 숫자만 — 주 연락처로 권장)';
COMMENT ON COLUMN customer.business_no IS '사업자등록번호 (숫자 10자리, 화면 000-00-00000, 삭제되지 않은 거래처끼리 유일)';
COMMENT ON COLUMN customer.zip_code IS '우편번호 (숫자 5자리)';
COMMENT ON COLUMN customer.address IS '기본 주소 (배송지)';
COMMENT ON COLUMN customer.address_detail IS '상세 주소';
COMMENT ON COLUMN customer.region IS '영업 지역 (시/구, 동선 관리용)';
COMMENT ON COLUMN customer.status IS '거래 상태: ACTIVE(거래중), INACTIVE(비활성 — 판매 등록 자동완성 제외)';
COMMENT ON COLUMN customer.memo IS '영업 메모 (화면에 개인정보 입력 자제 안내)';
COMMENT ON COLUMN customer.is_deleted IS '논리 삭제 여부';
COMMENT ON COLUMN customer.deleted_at IS '삭제 일시';
COMMENT ON COLUMN customer.deleted_by IS '삭제자 user_id';
COMMENT ON COLUMN customer.created_at IS '등록 일시';
COMMENT ON COLUMN customer.created_by IS '등록자 user_id';
COMMENT ON COLUMN customer.updated_at IS '수정 일시 (앱에서 갱신)';
COMMENT ON COLUMN customer.updated_by IS '수정자 user_id';
