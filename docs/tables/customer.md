# customer — 거래처(미용실)

## 개요
| 항목 | 내용 |
|---|---|
| 한글명 | 거래처(미용실) |
| 스키마 | `mirae` |
| 마이그레이션 | `V4__create_customer.sql` (T04-01, 2026-12-03) |
| 관련 기능 | F-CUS-01~05 — `docs/menus/M04-customer.md` |
| Java | `domain/customer` — `CustomerMapper`, `CustomerRow`, `CustomerInsertParam`, `CustomerStatus` |
| 삭제 정책 | 논리 삭제 (`is_deleted`) — 거래처 코드는 재사용하지 않는다. 사업자번호는 삭제된 거래처의 것은 다시 쓸 수 있다 |
| 개인정보 (ISMS P-1·P-2) | 대표자명·대표자 휴대폰만 개인정보 — 목록은 둘 다 마스킹(`김*희`, `010-****-5678`), 상세는 휴대폰만 마스킹, 원문 조회는 기록. 주민번호·계좌번호·생년월일은 칼럼이 없다 (수집 금지) |
| 암호화 | 휴대폰번호는 법령상 암호화 의무 대상이 아니라 평문 저장 + 접근 통제·마스킹·디스크 암호화로 보호 (`../08-table-spec.md` 6장) |
| 숫자만 저장 | `owner_phone`·`salon_tel`·`business_no`·`zip_code` — 하이픈은 앱이 입력에서 지우고 응답에서 붙인다 |

## 컬럼 명세
| # | 컬럼 | 타입 | NULL | 기본값 | 설명 |
|---|---|---|:-:|---|---|
| 1 | `customer_id` | BIGINT | N | IDENTITY (ALWAYS) | 거래처 ID (PK) |
| 2 | `customer_code` | VARCHAR(10) | N | | 거래처 코드 `C-0001` — `customer_code_seq` 로 자동 채번 (4자리 미만은 0 채움) |
| 3 | `salon_name` | VARCHAR(100) | N | | 상호(미용실명) |
| 4 | `owner_name` 🔒 | VARCHAR(50) | Y | | 대표자명 — 목록 마스킹 |
| 5 | `owner_phone` 🔒 | VARCHAR(11) | Y | | 대표자 휴대폰 (숫자만) — 목록·상세·로그 마스킹 |
| 6 | `salon_tel` | VARCHAR(11) | Y | | 매장 전화 (숫자만, 사업장 정보) |
| 7 | `business_no` | VARCHAR(10) | Y | | 사업자등록번호 (숫자 10자리) |
| 8 | `zip_code` | VARCHAR(5) | Y | | 우편번호 |
| 9 | `address` | VARCHAR(200) | Y | | 기본 주소 (배송지) |
| 10 | `address_detail` | VARCHAR(100) | Y | | 상세 주소 |
| 11 | `region` | VARCHAR(30) | Y | | 영업 지역 (시/구) |
| 12 | `status` | VARCHAR(20) | N | `'ACTIVE'` | 거래 상태: `ACTIVE`, `INACTIVE` |
| 13 | `memo` | VARCHAR(1000) | Y | | 영업 메모 (개인정보 입력 자제 안내) |
| 14 | `is_deleted` | BOOLEAN | N | `FALSE` | 논리 삭제 여부 |
| 15 | `deleted_at` | TIMESTAMPTZ | Y | | 삭제 일시 (삭제 시 필수 — `ck_customer_deleted`) |
| 16 | `deleted_by` | BIGINT | Y | | 삭제자 user_id (FK 없음) |
| 17 | `created_at` | TIMESTAMPTZ | N | `now()` | 등록 일시 |
| 18 | `created_by` | BIGINT | Y | | 등록자 user_id (FK 없음) |
| 19 | `updated_at` | TIMESTAMPTZ | N | `now()` | 수정 일시 (앱에서 갱신) |
| 20 | `updated_by` | BIGINT | Y | | 수정자 user_id (FK 없음) |

## 제약조건
| 이름 | 종류 | 내용 |
|---|---|---|
| `pk_customer` | PK | `customer_id` |
| `uk_customer_code` | UNIQUE | `customer_code` (삭제된 거래처 포함 — 재사용 금지) |
| `ck_customer_code` | CHECK | `customer_code ~ '^C-[0-9]{4,8}$'` |
| `ck_customer_salon_name` | CHECK | `btrim(salon_name) <> ''` |
| `ck_customer_owner_phone` | CHECK | `owner_phone ~ '^01[0-9]{8,9}$'` |
| `ck_customer_salon_tel` | CHECK | `salon_tel ~ '^0[0-9]{8,10}$'` |
| `ck_customer_business_no` | CHECK | `business_no ~ '^[0-9]{10}$'` |
| `ck_customer_zip_code` | CHECK | `zip_code ~ '^[0-9]{5}$'` |
| `ck_customer_status` | CHECK | `status IN ('ACTIVE', 'INACTIVE')` — Java `CustomerStatus` |
| `ck_customer_deleted` | CHECK | `NOT is_deleted OR deleted_at IS NOT NULL` |

## 인덱스
| 이름 | 컬럼 | 용도 |
|---|---|---|
| `pk_customer` | (`customer_id`) | PK |
| `uk_customer_code` | (`customer_code`) | 코드 조회, 중복 방지 |
| `uk_customer_business_no` | (`business_no`) WHERE `business_no IS NOT NULL AND is_deleted = FALSE` | 사업자번호 중복 방지 (부분 유일 인덱스 — 409 `BUSINESS_NO_DUPLICATED` 의 근거) |
| `idx_customer_salon_name` | (`salon_name`) | 상호 검색/정렬 |
| `idx_customer_region_status` | (`region`, `status`) WHERE `is_deleted = FALSE` | 지역·상태 필터 |

## 시퀀스
| 이름 | 용도 |
|---|---|
| `customer_code_seq` | 거래처 코드 번호. `nextval` 은 동시 요청에도 겹치지 않고, 롤백된 번호는 비어 다시 쓰이지 않는다 |

## 권한
| 계정 | 권한 |
|---|---|
| `mirae_owner` | 소유자 (DDL) |
| `mirae_app` | 테이블 SELECT, INSERT, UPDATE, DELETE / 시퀀스 USAGE, SELECT (V1 기본 권한) |

## DDL
```sql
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

CREATE SEQUENCE customer_code_seq START WITH 1 INCREMENT BY 1 NO CYCLE;
CREATE UNIQUE INDEX uk_customer_business_no ON customer (business_no) WHERE business_no IS NOT NULL AND is_deleted = FALSE;
CREATE INDEX idx_customer_salon_name ON customer (salon_name);
CREATE INDEX idx_customer_region_status ON customer (region, status) WHERE is_deleted = FALSE;
```

## 변경 이력
| 일자 | 내용 | Task |
|---|---|---|
| 2026-12-03 | 최초 생성 (거래처 + 코드 채번 시퀀스) | T04-01 |
