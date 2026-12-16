# 08. DB 테이블 정의서 (PostgreSQL 18)

> - 개념 설계(ERD, 업무 규칙)는 `03-database.md`, 이 문서는 **컬럼 단위 물리 설계**이다.
> - 이 문서는 설계 기준이며, 실제 테이블 생성은 각 task에서 **마이그레이션 SQL 승인 후** 반영한다. (`07-roadmap.md` 🔐)
> - 구현 중 설계가 바뀌면 이 문서를 먼저 고친 뒤 마이그레이션을 작성한다.
> - **실제로 생성된 테이블의 확정 명세와 DDL 은 `docs/tables/{테이블명}.md`** 에 있다. (생성 완료: `app_user`, `password_history`, `login_history` — V2, T01-01 / `product_category`, `product`, `product_sku` — V3, T03-01 / `customer` — V4, T04-01)

---

## 0. 공통 정의

### 0.1 표기
| 표기 | 의미 |
|---|---|
| PK / FK / UK | 기본키 / 외래키 / 유일 제약 |
| NN | NOT NULL |
| CK | CHECK 제약 |
| IDX | 인덱스 |
| 🔒 | 개인정보 또는 민감정보 (마스킹·접근 통제 대상) |

### 0.2 데이터 타입 규칙
| 용도 | 타입 | 비고 |
|---|---|---|
| 식별자 | `BIGINT GENERATED ALWAYS AS IDENTITY` | 앱에서 PK 직접 지정 불가 |
| 금액 | `NUMERIC(12,0)` | 원 단위, 최대 999,999,999,999 / Java `BigDecimal` |
| 수량 | `INTEGER` | CK 로 범위 제한 |
| 코드/상태 | `VARCHAR(n)` + CK | Java enum 이름과 동일한 대문자 영문 |
| 일시 | `TIMESTAMPTZ` | DB 는 UTC 저장, 화면은 Asia/Seoul / Java `OffsetDateTime` |
| 일자 | `DATE` | 판매일, 수금일 / Java `LocalDate` |
| 여부 | `BOOLEAN` | `is_` 접두어 |
| 비정형 | `JSONB` | 감사 로그 상세만 사용 |

### 0.3 공통 감사 컬럼 (업무 테이블 공통, 이하 각 표에서 "공통 감사 컬럼"으로 표기)
| 컬럼 | 타입 | NN | 기본값 | 설명 |
|---|---|:-:|---|---|
| created_at | TIMESTAMPTZ | ✅ | `now()` | 등록 일시 |
| created_by | BIGINT | | | 등록자 user_id (시스템 생성 시 NULL) |
| updated_at | TIMESTAMPTZ | ✅ | `now()` | 수정 일시 (앱에서 갱신) |
| updated_by | BIGINT | | | 수정자 user_id |

> `created_by`/`updated_by` 는 FK 를 걸지 않는다. (사용자는 물리 삭제하지 않으므로 무결성 문제 없음, 로그성 컬럼에 FK 를 걸면 잠금 경합만 늘어남)

### 0.4 논리 삭제 컬럼 (마스터 테이블: product, product_sku, customer)
| 컬럼 | 타입 | NN | 기본값 | 설명 |
|---|---|:-:|---|---|
| is_deleted | BOOLEAN | ✅ | `FALSE` | 삭제 여부 |
| deleted_at | TIMESTAMPTZ | | | 삭제 일시 |
| deleted_by | BIGINT | | | 삭제자 user_id |

### 0.5 DB 계정과 권한 (ISMS O-3, L-3)
| 계정 | 용도 | 권한 |
|---|---|---|
| `postgres` | DB 관리자 (설치·백업·복구) | superuser — 앱에서 사용 금지 |
| `mirae_owner` | **스키마 소유자, Flyway 마이그레이션 전용** | `mirae` 스키마 DDL |
| `mirae_app` | **애플리케이션 런타임** | 업무 테이블 SELECT/INSERT/UPDATE/DELETE, 시퀀스 USAGE · 로그 테이블·재고 원장(`inventory_transaction`, T05-01)은 **SELECT/INSERT만** |

- Spring 설정: `spring.datasource.*` = `mirae_app`, `spring.flyway.user/password` = `mirae_owner` (각각 환경변수로 주입)
- V1 마이그레이션에서 `ALTER DEFAULT PRIVILEGES` 로 이후 생성되는 테이블에 `mirae_app` DML 권한을 자동 부여하고, 로그 테이블 생성 시 `REVOKE UPDATE, DELETE` 를 수행한다.
- 계정명은 Flyway placeholder(`${appUser}`)로 받아 환경마다 바꿀 수 있게 한다. 테스트·로컬 개발(embedded-postgres)에서는 `MiraeDatabaseBootstrap` 이 동일 역할과 DB 를 생성한다.
- V1 (T00-04 구현): `mirae` 스키마는 Flyway 가 `mirae_owner` 소유로 생성(이력 테이블을 같은 스키마에 두기 위함) → V1 은 `GRANT USAGE ON SCHEMA`, `ALTER DEFAULT PRIVILEGES`(테이블 DML·시퀀스), `REVOKE ALL ON SCHEMA public FROM PUBLIC` 만 수행. `flyway_schema_history` 는 V1 이전에 생성되므로 `mirae_app` 은 조회 권한이 없다(의도된 동작).
- 로그 보관기간 경과분 삭제는 `mirae_owner` 권한의 운영 스크립트로 수행한다. (앱 계정은 로그 삭제 불가)

### 0.6 테이블 목록
| # | 테이블 | 한글명 | 구분 | 마이그레이션 | Task |
|---|---|---|---|---|---|
| 1 | `app_user` | 사용자 | 인증 | V2 | T01-01 |
| 2 | `password_history` | 비밀번호 이력 | 인증 | V2 | T01-01 |
| 3 | `login_history` | 접속 기록 | 로그 | V2 | T01-01 |
| 4 | `product_category` | 상품 카테고리 | 상품 | V3 | T03-01 |
| 5 | `product` | 상품 (공통 정보) | 상품 | V3 | T03-01 |
| 5-1 | `product_sku` | 상품 옵션 (재고 단위) | 상품 | V3 | T03-01 |
| 6 | `customer` | 거래처(미용실) | 거래처 | V4 | T04-01 |
| 7 | `inventory` | 현재고 | 재고 | V5 | T05-01 |
| 8 | `inventory_transaction` | 재고 변동 이력 | 재고 | V5 | T05-01 |
| 9 | `doc_sequence` | 문서번호 채번 | 공통 | V6 | T06-01 |
| 10 | `sales_order` | 판매 | 판매 | V6 | T06-01 |
| 11 | `sales_order_item` | 판매 품목 | 판매 | V6 | T06-01 |
| 12 | `audit_log` | 감사 로그 | 로그 | V7 | T08-01 |
| 13 | ~~`customer_product_price`~~ | 거래처별 특별 단가 — **취소** (만들지 않음) | 추천 | — | T09-02 취소 |
| 14 | `receipt` | 수금 | 수금 | **V8** ✅ | T09-01 |
| 15 | `spring_session` · `spring_session_attributes` | 로그인 세션 · 세션 속성 (Spring Session JDBC 공식 스키마 — 이름 규칙 예외, 명세 `docs/tables/`) | 인증 | **V9** ✅ | T11-01 |
| - | `flyway_schema_history` | 마이그레이션 이력 | Flyway 관리 | 자동 | T00-04 |

> 모든 테이블은 `mirae` 스키마에 생성한다. (스키마는 Flyway 가 생성, V1: 권한 설정)

---

## 1. app_user — 사용자

로그인 계정. 물리 삭제하지 않고 `DISABLED` 로 비활성화한다. (기능: F-AUTH, F-USER)

| # | 컬럼 | 타입 | NN | 기본값 | 키/제약 | 설명 |
|---|---|---|:-:|---|---|---|
| 1 | user_id | BIGINT | ✅ | IDENTITY | PK | 사용자 ID |
| 2 | login_id | VARCHAR(20) | ✅ | | UK, CK `^[a-z0-9]{4,20}$` | 로그인 아이디 (영문 소문자·숫자 4~20자) |
| 3 | password_hash 🔒 | VARCHAR(100) | ✅ | | | BCrypt 해시 (`{bcrypt}$2a$12$...`) — 응답/로그 출력 금지 |
| 4 | user_name | VARCHAR(50) | ✅ | | | 사용자 이름 |
| 5 | role | VARCHAR(20) | ✅ | | CK `ADMIN`,`USER` | 역할 |
| 6 | status | VARCHAR(20) | ✅ | `'ACTIVE'` | CK `ACTIVE`,`LOCKED`,`DISABLED` | 계정 상태 |
| 7 | failed_login_count | INTEGER | ✅ | `0` | CK `>= 0` | 연속 로그인 실패 횟수 (성공 시 0) |
| 8 | locked_until | TIMESTAMPTZ | | | | 잠금 해제 예정 시각 (5회 실패 시 now()+30분) |
| 9 | must_change_password | BOOLEAN | ✅ | `TRUE` | | 다음 로그인 시 비밀번호 변경 강제 |
| 10 | password_changed_at | TIMESTAMPTZ | | | | 최근 비밀번호 변경 시각 (90일 경과 안내 기준) |
| 11 | last_login_at | TIMESTAMPTZ | | | | 최근 로그인 성공 시각 (90일 미접속 경고 기준) |
| 12~15 | 공통 감사 컬럼 | | | | | |

| 인덱스 | 컬럼 | 용도 |
|---|---|---|
| `uk_app_user_login_id` | (login_id) | 로그인 조회, 중복 방지 |
| `idx_app_user_status` | (status) | 잠김/비활성 계정 조회 |

---

## 2. password_history — 비밀번호 이력

직전 비밀번호 재사용 금지(ISMS A-7)를 위해 과거 해시를 보관한다. 사용자당 **최근 2개만 유지**하고 오래된 행은 변경 시 삭제한다.

| # | 컬럼 | 타입 | NN | 기본값 | 키/제약 | 설명 |
|---|---|---|:-:|---|---|---|
| 1 | history_id | BIGINT | ✅ | IDENTITY | PK | |
| 2 | user_id | BIGINT | ✅ | | FK → app_user | 사용자 |
| 3 | password_hash 🔒 | VARCHAR(100) | ✅ | | | 과거 비밀번호 해시 |
| 4 | created_at | TIMESTAMPTZ | ✅ | `now()` | | 해당 비밀번호 사용 시작 시각 |

| 인덱스 | 컬럼 | 용도 |
|---|---|---|
| `idx_password_history_user` | (user_id, created_at DESC) | 사용자별 최근 이력 조회 |

---

## 3. login_history — 접속 기록 (로그 테이블)

ISMS 2.9.4 접속기록. **1년 이상 보관**, 앱 계정은 SELECT/INSERT만 가능. (F-AUTH-08, F-SYS-03)

| # | 컬럼 | 타입 | NN | 기본값 | 키/제약 | 설명 |
|---|---|---|:-:|---|---|---|
| 1 | history_id | BIGINT | ✅ | IDENTITY | PK | |
| 2 | user_id | BIGINT | | | (FK 없음) | 사용자 ID — 없는 아이디로 시도 시 NULL |
| 3 | login_id | VARCHAR(50) | ✅ | | | 입력된 아이디 (50자 초과분 절삭, 비밀번호 오입력 대비 원문 그대로 노출 금지 — 조회 화면에서 마스킹) |
| 4 | event_type | VARCHAR(20) | ✅ | | CK `LOGIN_SUCCESS`,`LOGIN_FAIL`,`ACCOUNT_LOCKED`,`LOGOUT` (V9 에서 `TOKEN_REUSE` 제거) | 이벤트 |
| 5 | fail_reason | VARCHAR(30) | | | CK `BAD_CREDENTIALS`,`LOCKED`,`DISABLED`,`RATE_LIMITED` | 실패 사유 (내부 분석용, 화면 응답에는 미노출) |
| 6 | client_ip | VARCHAR(45) | ✅ | | | 접속 IP (IPv6 최대 45자) |
| 7 | user_agent | VARCHAR(300) | | | | 브라우저 정보 (300자 절삭) |
| 8 | created_at | TIMESTAMPTZ | ✅ | `now()` | | 발생 일시 |

| 인덱스 | 컬럼 | 용도 |
|---|---|---|
| `idx_login_history_created` | (created_at) | 기간 조회, 보관기간 정리 |
| `idx_login_history_user` | (user_id, created_at DESC) | 사용자별 이력 |

---

## 4. product_category — 상품 카테고리

(F-PRD-01) `category_code` 는 상품코드 자동 채번 접두어로 쓰인다.

| # | 컬럼 | 타입 | NN | 기본값 | 키/제약 | 설명 |
|---|---|---|:-:|---|---|---|
| 1 | category_id | BIGINT | ✅ | IDENTITY | PK | |
| 2 | category_code | VARCHAR(5) | ✅ | | UK, CK `^[A-Z]{2,5}$` | 코드 접두어 (예: `PRM` 파마약, `SCS` 가위) |
| 3 | category_name | VARCHAR(50) | ✅ | | UK | 카테고리명 |
| 4 | sort_order | INTEGER | ✅ | `0` | | 화면 정렬 순서 |
| 5 | is_active | BOOLEAN | ✅ | `TRUE` | | 사용 여부 (미사용 시 등록 화면 선택지에서 제외) |
| 6 | last_product_seq | INTEGER | ✅ | `0` | CK `>= 0` | 상품코드 자동 채번 마지막 번호 (`UPDATE ... SET last_product_seq = last_product_seq + 1 RETURNING` 으로 원자적 증가) |
| 7~10 | 공통 감사 컬럼 | | | | | |

**초기 데이터 (V3 에 포함, 승인 시)**

| code | name | sort |
|---|---|:-:|
| PRM | 파마약 | 10 |
| CLR | 염모제 | 20 |
| RMV | 리무버·클리너 | 30 |
| PMD | 파마기기 | 40 |
| DRY | 드라이·아이롱 | 50 |
| SCS | 가위·커트도구 | 60 |
| SUP | 소모품(롯드·캡·호일) | 70 |
| ETC | 기타 | 99 |

---

## 5. product — 상품 (공통 정보)

(F-PRD-02~06) **상품 + 옵션 2단 구조** (2026-12-03 사용자 결정, T03-01): 상품은 카테고리·이름·브랜드처럼 옵션들이 함께 쓰는 정보만 갖고,
가격·안전재고·판매 상태·재고는 옵션(`product_sku`, 5-1장)이 갖는다. 같은 염모제의 호수(6N·7N…), 가위 사이즈처럼 **재고를 따로 세야 하는 단위가 옵션**이다.
옵션이 없는 상품도 **기본 옵션 1개**(옵션명 NULL)를 가진다 — 재고·판매는 항상 옵션만 가리키면 된다.
판매 이력이 있는 상품은 삭제 대신 옵션을 `STOPPED` 로 권장. 상품코드는 삭제 후에도 재사용하지 않는다(이력 추적).

| # | 컬럼 | 타입 | NN | 기본값 | 키/제약 | 설명 |
|---|---|---|:-:|---|---|---|
| 1 | product_id | BIGINT | ✅ | IDENTITY | PK | |
| 2 | product_code | VARCHAR(16) | ✅ | | UK, CK `^[A-Z0-9-]{3,16}$` | 상품코드 — 미입력 시 `{카테고리코드}-{4자리}`(예: `CLR-0001`) 자동 채번, 직접 입력 가능. 옵션 코드(`-01`)가 붙어도 20자 이내가 되도록 16자 제한 |
| 3 | category_id | BIGINT | ✅ | | FK → product_category | 카테고리 |
| 4 | product_name | VARCHAR(100) | ✅ | | | 상품명 |
| 5 | brand | VARCHAR(50) | | | | 브랜드/제조사 |
| 6 | spec | VARCHAR(50) | | | | 공통 규격·용량 (예: 1000ml). 옵션마다 다르면 옵션명에 쓴다 |
| 7 | unit | VARCHAR(10) | ✅ | `'EA'` | CK `EA`,`BOTTLE`,`BOX`,`SET` | 재고·판매 단위 (모든 옵션 공통 — 포장 단위가 다르면 별도 상품) |
| 8 | memo | VARCHAR(500) | | | | 메모 |
| 9 | last_sku_seq | INTEGER | ✅ | `0` | CK `>= 0` | 옵션 코드 순번(`-01`, `-02`…) 마지막 번호 (`UPDATE ... SET last_sku_seq = last_sku_seq + 1 RETURNING` 으로 원자적 증가) |
| 10~12 | 논리 삭제 컬럼 | | | | | |
| 13~16 | 공통 감사 컬럼 | | | | | |

| 인덱스 | 컬럼 | 용도 |
|---|---|---|
| `uk_product_code` | (product_code) | 코드 조회, 중복 방지 |
| `idx_product_category` | (category_id) WHERE is_deleted = FALSE | 카테고리 필터 (부분 인덱스), 카테고리 삭제 가능 여부 확인 |
| `idx_product_name` | (product_name) | 이름 정렬/접두 검색 (부분일치 검색 성능 필요 시 pg_trgm 별도 승인) |

**앱이 지키는 규칙** (DB 제약으로 표현하기 어려워 서비스에서 강제)
- 삭제되지 않은 상품은 삭제되지 않은 옵션을 **1개 이상** 가진다
- 기본 옵션(옵션명 NULL)이 있으면 그 상품의 유일한 옵션이다 — 옵션을 추가하려면 기본 옵션에 먼저 이름을 붙인다
- 상품을 삭제하면 옵션도 모두 논리 삭제 (재고가 남은 옵션이 있으면 409)

---

## 5-1. product_sku — 상품 옵션 (재고 단위)

(F-PRD-02~06) 재고·판매가 가리키는 **실제 재고 단위(SKU)**. 화면에서는 "옵션" 으로 부른다.

| # | 컬럼 | 타입 | NN | 기본값 | 키/제약 | 설명 |
|---|---|---|:-:|---|---|---|
| 1 | sku_id | BIGINT | ✅ | IDENTITY | PK | |
| 2 | product_id | BIGINT | ✅ | | FK → product | 상품 |
| 3 | sku_code | VARCHAR(20) | ✅ | | UK, CK `^[A-Z0-9-]{3,20}$` | 옵션 코드 — 옵션이 있으면 `{상품코드}-{2자리}`(예: `CLR-0001-01`, 99 초과 시 3자리), 기본 옵션은 상품코드와 같음(`SCS-0001`). 직접 입력(제조사 코드) 가능. 삭제 후에도 재사용하지 않는다 |
| 4 | option_name | VARCHAR(50) | | | CK 빈 문자열 금지 | 옵션명 (예: `7N 자연갈색`, `6.0inch`, `1000ml`). **NULL = 기본 옵션** (옵션 없는 상품) |
| 5 | purchase_price 🔒 | NUMERIC(12,0) | ✅ | `0` | CK `>= 0` | 매입가 — **ADMIN 만 조회** |
| 6 | sale_price | NUMERIC(12,0) | ✅ | | CK `>= 0` | 기본 판매가 (부가세 포함) |
| 7 | safety_stock | INTEGER | ✅ | `0` | CK `0 ~ 99999` | 안전재고 (미만 시 부족 알림) — 옵션마다 (많이 나가는 호수는 높게) |
| 8 | status | VARCHAR(20) | ✅ | `'ON_SALE'` | CK `ON_SALE`,`STOPPED` | 판매 상태 (`STOPPED` 는 판매 등록 자동완성에서 제외) |
| 9 | sort_order | INTEGER | ✅ | `0` | | 상품 안에서 옵션 표시 순서 |
| 10~12 | 논리 삭제 컬럼 | | | | | |
| 13~16 | 공통 감사 컬럼 | | | | | |

| 인덱스 | 컬럼 | 용도 |
|---|---|---|
| `uk_product_sku_code` | (sku_code) | 코드 조회, 중복 방지 (삭제된 옵션 포함 — 재사용 금지) |
| `uk_product_sku_option` | (product_id, lower(COALESCE(option_name, ''))) WHERE is_deleted = FALSE | 한 상품 안에서 옵션명 중복 방지 (대소문자 무시 — `7N`/`7n`), 상품별 옵션 조회 |

- 옵션 코드와 상품코드는 같은 이름 공간처럼 다룬다: 상품코드를 정할 때 이미 있는 옵션 코드와 겹치지 않는지도 확인한다 (예: 다른 상품의 `CLR-0001-01`)

---

## 6. customer — 거래처(미용실)

(F-CUS) 개인정보 최소 수집(ISMS P-1). **대표자 휴대폰(개인정보)** 과 **매장 전화(사업장 정보)** 를 분리해, 가능한 매장 전화를 주 연락처로 쓰도록 유도한다.

| # | 컬럼 | 타입 | NN | 기본값 | 키/제약 | 설명 |
|---|---|---|:-:|---|---|---|
| 1 | customer_id | BIGINT | ✅ | IDENTITY | PK | |
| 2 | customer_code | VARCHAR(10) | ✅ | | UK | 거래처 코드 `C-0001` (시퀀스 `customer_code_seq` 로 채번) |
| 3 | salon_name | VARCHAR(100) | ✅ | | | 상호(미용실명) |
| 4 | owner_name 🔒 | VARCHAR(50) | | | | 대표자명 — 목록 마스킹 `김*희` |
| 5 | owner_phone 🔒 | VARCHAR(11) | | | CK `^01[0-9]{8,9}$` | 대표자 휴대폰 (숫자만 저장) — 목록/로그 마스킹 `010-****-5678` |
| 6 | salon_tel | VARCHAR(11) | | | CK `^0[0-9]{8,10}$` | 매장 전화 (숫자만 저장) |
| 7 | business_no | VARCHAR(10) | | | CK `^[0-9]{10}$` | 사업자등록번호 (숫자만 저장, 화면 `000-00-00000`) |
| 8 | zip_code | VARCHAR(5) | | | CK `^[0-9]{5}$` | 우편번호 |
| 9 | address | VARCHAR(200) | | | | 기본 주소 (배송지) |
| 10 | address_detail | VARCHAR(100) | | | | 상세 주소 |
| 11 | region | VARCHAR(30) | | | | 영업 지역 (시/구, 동선 관리용) |
| 12 | status | VARCHAR(20) | ✅ | `'ACTIVE'` | CK `ACTIVE`,`INACTIVE` | 거래 상태 |
| 13 | memo | VARCHAR(1000) | | | | 영업 메모 (화면에 "개인정보 입력 자제" 안내) |
| 14~16 | 논리 삭제 컬럼 | | | | | |
| 17~20 | 공통 감사 컬럼 | | | | | |

| 인덱스 | 컬럼 | 용도 |
|---|---|---|
| `uk_customer_code` | (customer_code) | |
| `uk_customer_business_no` | (business_no) WHERE business_no IS NOT NULL AND is_deleted = FALSE | 사업자번호 중복 방지 (부분 유일 인덱스) |
| `idx_customer_salon_name` | (salon_name) | 검색/정렬 |
| `idx_customer_region_status` | (region, status) WHERE is_deleted = FALSE | 지역 필터 |

> 휴대폰번호는 법령상 암호화 의무 대상(고유식별정보·비밀번호·바이오정보·계좌/카드번호)은 아니므로 평문 저장 + 접근 통제·마스킹·디스크 암호화로 보호한다. 수집 항목을 늘릴 때는 이 판단을 다시 검토한다.

---

## 7. inventory — 현재고

**옵션(SKU)당 1행**. **현재고의 단일 원천**. 옵션 생성 시 같은 트랜잭션에서 수량 0으로 생성한다. (F-INV-01)

| # | 컬럼 | 타입 | NN | 기본값 | 키/제약 | 설명 |
|---|---|---|:-:|---|---|---|
| 1 | sku_id | BIGINT | ✅ | | PK, FK → product_sku | 옵션 (재고 단위) |
| 2 | quantity | INTEGER | ✅ | `0` | CK `>= 0` | 현재고 (DB 차원 음수 차단) |
| 3 | last_inbound_at | TIMESTAMPTZ | | | | 최근 입고 일시 (화면 표시용) |
| 4 | updated_at | TIMESTAMPTZ | ✅ | `now()` | | 최근 변동 일시 |
| 5 | updated_by | BIGINT | | | | 최근 변동자 |

- 변경 절차: `SELECT quantity FROM inventory WHERE sku_id = ? FOR UPDATE` → 검증 → `UPDATE` + `inventory_transaction INSERT` (한 트랜잭션)
- 여러 옵션을 한 번에 바꿀 때(판매 확정)는 **sku_id 오름차순**으로 잠가 교착(deadlock)을 막는다.
- (T05-01 구현) 기존 옵션의 재고 행은 V5 가 수량 0 으로 채운다. 상품·옵션 삭제 전 재고 확인도 같은 순서로 잠근다 (`PRODUCT_HAS_STOCK`)

---

## 8. inventory_transaction — 재고 변동 이력

모든 재고 증감의 원장. **수정·삭제 없음** — 정정은 반대 방향 조정으로. (F-INV-02~04)

| # | 컬럼 | 타입 | NN | 기본값 | 키/제약 | 설명 |
|---|---|---|:-:|---|---|---|
| 1 | txn_id | BIGINT | ✅ | IDENTITY | PK | |
| 2 | sku_id | BIGINT | ✅ | | FK → product_sku | 옵션 (재고 단위) |
| 3 | txn_type | VARCHAR(20) | ✅ | | CK `INBOUND`,`SALE_OUT`,`SALE_CANCEL_IN`,`ADJUST_IN`,`ADJUST_OUT` | 변동 유형 |
| 4 | quantity | INTEGER | ✅ | | CK `1 ~ 99999` | 변동 수량 (항상 양수, 증감 방향은 txn_type 으로 판단) |
| 5 | quantity_after | INTEGER | ✅ | | CK `>= 0` | 변동 후 재고 |
| 6 | ref_type | VARCHAR(20) | ✅ | | CK `SALES_ORDER`,`MANUAL` | 발생 출처 |
| 7 | ref_id | BIGINT | | | | 출처 ID (판매면 order_id) |
| 8 | reason_code | VARCHAR(20) | | | CK `DAMAGED`,`LOST`,`EXPIRED`,`STOCKTAKE`,`SAMPLE`,`ETC` | 조정 사유 — **ADJUST_* 일 때 필수** (CK) |
| 9 | supplier_name | VARCHAR(100) | | | | 매입처명 (INBOUND 시 선택 입력) |
| 10 | memo | VARCHAR(500) | | | | 메모 |
| 11 | created_at | TIMESTAMPTZ | ✅ | `now()` | | 발생 일시 |
| 12 | created_by | BIGINT | | | | 처리자 |

**복합 CHECK 제약**
```sql
CONSTRAINT ck_inv_txn_ref CHECK (
    (txn_type IN ('SALE_OUT','SALE_CANCEL_IN') AND ref_type = 'SALES_ORDER' AND ref_id IS NOT NULL)
 OR (txn_type IN ('INBOUND','ADJUST_IN','ADJUST_OUT') AND ref_type = 'MANUAL')
),
CONSTRAINT ck_inv_txn_reason CHECK (
    txn_type NOT IN ('ADJUST_IN','ADJUST_OUT') OR reason_code IS NOT NULL
)
```

| 인덱스 | 컬럼 | 용도 |
|---|---|---|
| `idx_inv_txn_sku_created` | (sku_id, created_at DESC) | 옵션별 이력 |
| `idx_inv_txn_created` | (created_at) | 기간 조회 |
| `idx_inv_txn_ref` | (ref_type, ref_id) | 판매 건 → 재고 이력 추적 |

- (T05-01 구현) 제약·인덱스 이름은 `ck_inventory_transaction_*`·`idx_inventory_transaction_*` 로 풀어 쓴다. `reason_code` 허용값 CHECK, `supplier_name` 공백 금지 CHECK 추가. **앱 계정 `UPDATE`·`DELETE` 회수** (원장 위변조 방지, 2026-12-03 승인) — 확정 명세: `docs/tables/inventory_transaction.md`

---

## 9. doc_sequence — 문서번호 채번

판매번호(`SO-20261127-0001`)처럼 **일자별로 1부터 다시 시작하는 번호**를 동시성 안전하게 발급한다.

| # | 컬럼 | 타입 | NN | 기본값 | 키/제약 | 설명 |
|---|---|---|:-:|---|---|---|
| 1 | seq_type | VARCHAR(20) | ✅ | | PK(1), CK `SALES_ORDER` | 문서 종류 (향후 `RECEIPT` 등 추가) |
| 2 | seq_date | DATE | ✅ | | PK(2) | 기준 일자 |
| 3 | last_value | INTEGER | ✅ | | CK `>= 1` | 마지막 발급 번호 |

```sql
-- 채번: 행이 없으면 1로 생성, 있으면 +1 (한 문장으로 원자적 처리 → 중복 번호 불가)
INSERT INTO mirae.doc_sequence (seq_type, seq_date, last_value)
VALUES (#{seqType}, #{seqDate}, 1)
ON CONFLICT (seq_type, seq_date)
DO UPDATE SET last_value = mirae.doc_sequence.last_value + 1
RETURNING last_value;
```

---

## 10. sales_order — 판매

(F-SAL) 상태 전이 `DRAFT → CONFIRMED → CANCELED`, DRAFT 는 물리 삭제 가능(품목 CASCADE).

| # | 컬럼 | 타입 | NN | 기본값 | 키/제약 | 설명 |
|---|---|---|:-:|---|---|---|
| 1 | order_id | BIGINT | ✅ | IDENTITY | PK | |
| 2 | order_no | VARCHAR(20) | ✅ | | UK | 판매번호 `SO-yyyyMMdd-0001` (doc_sequence 채번) |
| 3 | customer_id | BIGINT | ✅ | | FK → customer | 거래처 |
| 4 | order_date | DATE | ✅ | | | 판매일 |
| 5 | status | VARCHAR(20) | ✅ | `'DRAFT'` | CK `DRAFT`,`CONFIRMED`,`CANCELED` | 상태 |
| 6 | total_amount | NUMERIC(12,0) | ✅ | `0` | CK `>= 0` | 합계 (부가세 포함, Σ 품목 금액 — 서버 계산) |
| 7 | supply_amount | NUMERIC(12,0) | ✅ | `0` | CK `>= 0` | 공급가액 = round(total / 1.1) |
| 8 | vat_amount | NUMERIC(12,0) | ✅ | `0` | CK `>= 0` | 세액 = total − supply (CK `supply_amount + vat_amount = total_amount`) |
| 9 | memo | VARCHAR(500) | | | | 메모 |
| 10 | confirmed_at | TIMESTAMPTZ | | | | 확정 일시 |
| 11 | confirmed_by | BIGINT | | | | 확정자 |
| 12 | canceled_at | TIMESTAMPTZ | | | | 취소 일시 |
| 13 | canceled_by | BIGINT | | | | 취소자 |
| 14 | cancel_reason | VARCHAR(200) | | | | 취소 사유 |
| 15~18 | 공통 감사 컬럼 | | | | | `created_by` = 등록자 (USER 취소 권한 판단 기준) |

**복합 CHECK 제약**
```sql
CONSTRAINT ck_sales_order_amount   CHECK (supply_amount + vat_amount = total_amount),
CONSTRAINT ck_sales_order_confirm  CHECK (status = 'DRAFT' OR confirmed_at IS NOT NULL),
CONSTRAINT ck_sales_order_cancel   CHECK (status <> 'CANCELED' OR (canceled_at IS NOT NULL AND cancel_reason IS NOT NULL))
```

| 인덱스 | 컬럼 | 용도 |
|---|---|---|
| `uk_sales_order_no` | (order_no) | 번호 조회 |
| `idx_sales_order_customer_date` | (customer_id, order_date DESC) | 거래처별 이력, 재구매 주기 계산 |
| `idx_sales_order_date_status` | (order_date, status) | 기간 목록, 매출 집계 |

> 부가세 계산 방식은 `01-requirements.md` Q1 기본값(단가 = 부가세 포함) 기준이며, 결정이 바뀌면 이 표와 계산식을 함께 고친다.

---

## 11. sales_order_item — 판매 품목

품목 시점의 상품 정보를 **스냅샷**으로 저장해, 상품 정보가 바뀌어도 과거 판매·명세서는 변하지 않는다.

| # | 컬럼 | 타입 | NN | 기본값 | 키/제약 | 설명 |
|---|---|---|:-:|---|---|---|
| 1 | item_id | BIGINT | ✅ | IDENTITY | PK | |
| 2 | order_id | BIGINT | ✅ | | FK → sales_order **ON DELETE CASCADE** | 판매 (DRAFT 삭제 시 품목 함께 삭제) |
| 3 | line_no | SMALLINT | ✅ | | CK `1 ~ 100`, UK(order_id, line_no) | 행 번호 (화면 순서) |
| 4 | sku_id | BIGINT | ✅ | | FK → product_sku, UK(order_id, sku_id) | 옵션 (같은 판매에 같은 옵션 중복 불가 — 수량 합산) |
| 5 | sku_code_snapshot | VARCHAR(20) | ✅ | | | 판매 시점 옵션 코드 |
| 6 | product_name_snapshot | VARCHAR(100) | ✅ | | | 판매 시점 상품명 |
| 7 | option_name_snapshot | VARCHAR(50) | | | | 판매 시점 옵션명 (기본 옵션이면 NULL) |
| 8 | spec_snapshot | VARCHAR(50) | | | | 판매 시점 규격 |
| 9 | unit_snapshot | VARCHAR(10) | ✅ | | | 판매 시점 단위 |
| 10 | quantity | INTEGER | ✅ | | CK `1 ~ 99999` | 수량 |
| 11 | base_price | NUMERIC(12,0) | ✅ | | CK `>= 0` | 적용 기준가 (옵션 기본 판매가) — 수동 변경 추적용 |
| 12 | unit_price | NUMERIC(12,0) | ✅ | | CK `>= 0` | 실제 판매 단가 |
| 13 | amount | NUMERIC(12,0) | ✅ | | CK `amount = quantity * unit_price` | 금액 |

| 인덱스 | 컬럼 | 용도 |
|---|---|---|
| `uk_sales_item_line` | (order_id, line_no) | |
| `uk_sales_item_sku` | (order_id, sku_id) | 중복 옵션 방지 |
| `idx_sales_item_sku` | (sku_id) | 옵션별 판매 집계 (상품별은 product_sku 조인) |

> 공통 감사 컬럼은 두지 않는다. (상위 sales_order 와 생명주기가 같음)

- (T06-01 구현) 9~11장 3개 테이블 V6 생성 — 확정 명세: `docs/tables/doc_sequence.md`, `sales_order.md`, `sales_order_item.md`

---

## 12. audit_log — 감사 로그 (로그 테이블)

중요 행위 기록(ISMS L-2). 앱 계정은 SELECT/INSERT만 가능. **3년 보관**. (F-SYS-01~02)

| # | 컬럼 | 타입 | NN | 기본값 | 키/제약 | 설명 |
|---|---|---|:-:|---|---|---|
| 1 | audit_id | BIGINT | ✅ | IDENTITY | PK | |
| 2 | user_id | BIGINT | | | (FK 없음) | 행위자 (시스템 작업 시 NULL) |
| 3 | login_id | VARCHAR(20) | | | | 행위자 아이디 스냅샷 |
| 4 | action | VARCHAR(30) | ✅ | | CK `CREATE`,`UPDATE`,`DELETE`,`CONFIRM`,`CANCEL`,`ADJUST`,`UNLOCK`,`RESET_PASSWORD`,`CHANGE_ROLE`,`CHANGE_PASSWORD`(T08-01 추가),`VIEW_PERSONAL_INFO`,`DOWNLOAD`,`PURGE_LOG` | 행위 |
| 5 | target_type | VARCHAR(30) | ✅ | | CK `USER`,`CUSTOMER`,`SALES_ORDER`,`PRODUCT_CATEGORY`,`PRODUCT`,`PRODUCT_SKU`,`INVENTORY`,`AUDIT_LOG`,`LOGIN_HISTORY` | 대상 종류 |
| 6 | target_id | BIGINT | | | | 대상 ID |
| 7 | detail | JSONB | | | CK JSON 객체만 | `{"target":{식별},"changes":{"항목":{"before","after"}},…}` (T08-01 확정 — 바뀐 항목만) — **개인정보는 마스킹 후 저장, 비밀번호 해시 저장 금지** |
| 8 | client_ip | VARCHAR(45) | | | | 요청 IP |
| 9 | created_at | TIMESTAMPTZ | ✅ | `now()` | | 발생 일시 |

| 인덱스 | 컬럼 | 용도 |
|---|---|---|
| `idx_audit_log_created` | (created_at) | 기간 조회, 정리 |
| `idx_audit_log_target` | (target_type, target_id) | 특정 대상 변경 이력 |
| `idx_audit_log_user` | (user_id, created_at DESC) | 사용자별 행위 |

> 생성된 명세·DDL: [`docs/tables/audit_log.md`](tables/audit_log.md) (T08-01)

---

## 13. customer_product_price — 거래처별 특별 단가 (추천, T09-02) — **취소**

> 2026-12-09 사용자 결정 — 거래처 × 상품마다 등록·관리하는 부담이 커서 취소, 대신 판매 등록 화면에 지난번 판매 단가 표시(T09-07). 아래 설계는 기록으로만 남기며 테이블은 만들지 않는다.

| # | 컬럼 | 타입 | NN | 기본값 | 키/제약 | 설명 |
|---|---|---|:-:|---|---|---|
| 1 | customer_id | BIGINT | ✅ | | PK(1), FK → customer | 거래처 |
| 2 | sku_id | BIGINT | ✅ | | PK(2), FK → product_sku | 옵션 (화면에서 "모든 옵션에 적용" 제공) |
| 3 | unit_price | NUMERIC(12,0) | ✅ | | CK `>= 0` | 특별 단가 (부가세 포함) |
| 4 | memo | VARCHAR(200) | | | | 사유 (예: 단골 할인) |
| 5~8 | 공통 감사 컬럼 | | | | | |

| 인덱스 | 컬럼 | 용도 |
|---|---|---|
| `idx_cpp_sku` | (sku_id) | 옵션 기준 조회 |

---

## 14. receipt — 수금 (추천, T09-01)

결제 연동 없이 **받은 돈을 기록**한다. 금융정보(계좌번호 등) 저장 금지. 정정은 논리 삭제 후 재등록.

| # | 컬럼 | 타입 | NN | 기본값 | 키/제약 | 설명 |
|---|---|---|:-:|---|---|---|
| 1 | receipt_id | BIGINT | ✅ | IDENTITY | PK | |
| 2 | customer_id | BIGINT | ✅ | | FK → customer | 거래처 |
| 3 | receipt_date | DATE | ✅ | | | 수금일 |
| 4 | amount | NUMERIC(12,0) | ✅ | | CK `> 0` | 수금액 |
| 5 | method | VARCHAR(20) | ✅ | | CK `CASH`,`TRANSFER`,`CARD`,`ETC` | 수금 방법 |
| 6 | memo | VARCHAR(200) | | | | 메모 |
| 7 | is_deleted | BOOLEAN | ✅ | `FALSE` | | 삭제 여부 |
| 8 | deleted_at | TIMESTAMPTZ | | | | |
| 9 | deleted_by | BIGINT | | | | |
| 10~13 | 공통 감사 컬럼 | | | | | |

| 인덱스 | 컬럼 | 용도 |
|---|---|---|
| `idx_receipt_customer_date` | (customer_id, receipt_date DESC) WHERE is_deleted = FALSE | 거래처별 수금, 미수금 계산 |
| `idx_receipt_date` | (receipt_date) WHERE is_deleted = FALSE | 전체 거래처 수금 내역 기간 조회 (T09-01 추가) |

> 생성된 명세·DDL: [`docs/tables/receipt.md`](tables/receipt.md) (T09-01, V8). 제약 이름 `ck_receipt_deleted`(삭제 시 삭제 일시 필수) 추가, 감사 로그 대상 종류에 `RECEIPT` 추가.

---

## 15. 시퀀스

| 시퀀스 | 용도 | 비고 |
|---|---|---|
| `customer_code_seq` | 거래처 코드 `C-` + 4자리 | 9999 초과 시 자릿수 자동 확장 (`C-10000`) |
| IDENTITY 시퀀스 | 각 테이블 PK | 테이블 생성 시 자동 |

---

## 16. 변경 이력

| 일자 | 내용 | Task |
|---|---|---|
| 2026-12-16 | `spring_session`·`spring_session_attributes` 생성(V9 — Spring Session JDBC 공식 스키마), `login_history.event_type` CHECK 에서 `TOKEN_REUSE` 제거 — JWT·Redis 대신 서버 세션 로그인 (2026-12-16 승인) | T11-01 |
| 2026-12-09 | `receipt` 생성(V8 — 계획의 V9 에서 앞당김): 기간 조회 인덱스 `idx_receipt_date`·삭제 일시 CHECK 추가, `audit_log` 대상 종류에 `RECEIPT` (2026-12-09 승인) | T09-01 |
| 2026-11-27 | 최초 작성 (14개 테이블, DB 계정 분리, 채번 방식 확정) | T00-01 |
| 2026-12-08 | `doc_sequence`·`sales_order`·`sales_order_item` 생성(V6): 제약·인덱스 이름을 `ck_sales_order_*`·`uk_sales_order_item_*` 등으로 풀어 씀, 판매번호 형식(`SO-yyyyMMdd-` + 4~8자리)·취소 사유 공백 금지 CHECK 추가, 판매번호는 판매일 기준 채번 (2026-12-08 승인) | T06-01 |
| 2026-12-03 | `inventory`·`inventory_transaction` 생성(V5): 재고 이력 앱 계정 수정·삭제 권한 회수, `reason_code`·`supplier_name` CHECK 추가, 기존 옵션 재고 행 채움 | T05-01 |
| 2026-12-03 | **상품 + 옵션 2단 구조**: `product` 는 공통 정보(가격·안전재고·상태 → 옵션으로 이동, `last_sku_seq` 추가, 코드 16자), `product_sku`(옵션 = 재고 단위) 신설. `inventory`·`inventory_transaction`·`sales_order_item`·`customer_product_price` 의 `product_id` → `sku_id`, 판매 품목에 옵션명 스냅샷 (사용자 결정 — 색상·호수별 재고 관리) | T03-01 |
