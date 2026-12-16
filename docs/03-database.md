# 03. 데이터베이스 설계 (PostgreSQL)

> 스키마 변경은 **승인 후** 마이그레이션 파일(`src/main/resources/db/migration/V{n}__{설명}.sql`)로만 반영한다.
> 아래 설계는 초안이며, 각 테이블은 해당 task에서 승인을 받고 생성한다.
> **컬럼 단위 물리 설계(타입·제약·인덱스)는 [08-table-spec.md](08-table-spec.md) 를 기준으로 한다.**

## 1. 공통 규칙

| 규칙 | 내용 |
|---|---|
| 스키마 | `mirae` (public 미사용) |
| 이름 | 테이블·컬럼 snake_case, 테이블은 단수형 (`product`, `customer`) — 예약어 `user` 는 `app_user` |
| PK | `BIGINT GENERATED ALWAYS AS IDENTITY` |
| 금액 | `NUMERIC(12,0)` (원 단위, 부가세 포함가) |
| 수량 | `INTEGER` + `CHECK` 제약 |
| 일시 | `TIMESTAMPTZ` (서버 타임존 Asia/Seoul) |
| 감사 컬럼 | `created_at`, `created_by`, `updated_at`, `updated_by` (모든 업무 테이블) |
| 삭제 | 마스터 데이터는 논리 삭제 `is_deleted BOOLEAN NOT NULL DEFAULT FALSE` |
| 상태값 | `VARCHAR(20)` + `CHECK (... IN (...))` (Java enum 과 1:1) |
| DB 계정 | 스키마 소유·마이그레이션 `mirae_owner` / 앱 런타임 `mirae_app`(DML만, 로그 테이블은 SELECT·INSERT만) — 08 문서 0.5 |

---

## 2. ERD

```mermaid
erDiagram
    app_user ||--o{ login_history : "접속기록"
    app_user ||--o{ audit_log : "행위"
    product_category ||--o{ product : "분류"
    product ||--|{ product_sku : "옵션(재고 단위)"
    product_sku ||--|| inventory : "현재고"
    product_sku ||--o{ inventory_transaction : "입출고 이력"
    customer ||--o{ sales_order : "주문"
    sales_order ||--|{ sales_order_item : "품목"
    product_sku ||--o{ sales_order_item : "판매 옵션"
    customer ||--o{ receipt : "수금(추천)"

    app_user {
        bigint user_id PK
        varchar login_id UK
        varchar password_hash
        varchar user_name
        varchar role "ADMIN|USER"
        varchar status "ACTIVE|LOCKED|DISABLED"
        int failed_login_count
        timestamptz locked_until
        boolean must_change_password
        timestamptz password_changed_at
        timestamptz last_login_at
    }
    product_category {
        bigint category_id PK
        varchar category_code UK "상품코드 접두어"
        varchar category_name UK
        int sort_order
        boolean is_active
        int last_product_seq
    }
    product {
        bigint product_id PK
        varchar product_code UK "CLR-0001"
        bigint category_id FK
        varchar product_name
        varchar brand
        varchar spec "공통 규격/용량"
        varchar unit "EA|BOTTLE|BOX|SET"
        int last_sku_seq
        boolean is_deleted
    }
    product_sku {
        bigint sku_id PK
        bigint product_id FK
        varchar sku_code UK "CLR-0001-01"
        varchar option_name "NULL=기본 옵션"
        numeric purchase_price "매입가"
        numeric sale_price "기본 판매가"
        int safety_stock "안전재고"
        varchar status "ON_SALE|STOPPED"
        boolean is_deleted
    }
    inventory {
        bigint sku_id PK,FK
        int quantity "CHECK >= 0"
        timestamptz last_inbound_at
    }
    inventory_transaction {
        bigint txn_id PK
        bigint sku_id FK
        varchar txn_type "INBOUND|SALE_OUT|SALE_CANCEL_IN|ADJUST_IN|ADJUST_OUT"
        int quantity "CHECK > 0"
        int quantity_after
        varchar ref_type "SALES_ORDER|MANUAL"
        bigint ref_id
        varchar reason
    }
    customer {
        bigint customer_id PK
        varchar customer_code UK
        varchar salon_name
        varchar owner_name
        varchar business_no
        varchar owner_phone "개인정보-마스킹"
        varchar salon_tel "매장 전화"
        varchar address
        varchar region
        varchar status "ACTIVE|INACTIVE"
        boolean is_deleted
    }
    sales_order {
        bigint order_id PK
        varchar order_no UK "SO-YYYYMMDD-0001"
        bigint customer_id FK
        date order_date
        varchar status "DRAFT|CONFIRMED|CANCELED"
        numeric total_amount
        timestamptz confirmed_at
        timestamptz canceled_at
        varchar cancel_reason
    }
    sales_order_item {
        bigint item_id PK
        bigint order_id FK
        bigint sku_id FK
        varchar product_name_snapshot
        varchar option_name_snapshot
        int quantity
        numeric unit_price
        numeric amount
    }
    login_history {
        bigint history_id PK
        bigint user_id FK "nullable"
        varchar login_id
        varchar event_type "LOGIN_SUCCESS|LOGIN_FAIL|ACCOUNT_LOCKED|LOGOUT"
        varchar client_ip
        varchar user_agent
        timestamptz created_at
    }
    audit_log {
        bigint audit_id PK
        bigint user_id "행위자 (FK 없음)"
        varchar action "CREATE|UPDATE|DELETE|CONFIRM|CANCEL|ADJUST|UNLOCK|RESET_PASSWORD|CHANGE_ROLE|CHANGE_PASSWORD|VIEW_PERSONAL_INFO|DOWNLOAD|PURGE_LOG"
        varchar target_type
        bigint target_id
        jsonb detail "변경 전/후 (개인정보 마스킹)"
        varchar client_ip
        timestamptz created_at
    }
    customer_product_price {
        bigint customer_id PK,FK
        bigint sku_id PK,FK
        numeric unit_price
    }
    receipt {
        bigint receipt_id PK
        bigint customer_id FK
        date receipt_date
        numeric amount
        varchar method "CASH|TRANSFER|CARD|ETC"
        varchar memo
    }
```

---

## 3. 테이블별 핵심 규칙

### 3.1 app_user (사용자)
- `password_hash`: BCrypt(strength 12). 평문/가역 암호화 금지
- `status=LOCKED` + `locked_until`: 5회 실패 시 30분 잠금, 관리자 즉시 해제 가능
- `must_change_password`: 최초 생성/초기화 시 TRUE → 변경 전에는 비밀번호 변경 API 외 접근 차단(403)
- 직전 비밀번호 재사용 금지를 위해 `password_history` 에 최근 2개 해시 보관

### 3.2 product / product_sku (상품 + 옵션, 2026-12-03 결정)
- **상품 = 공통 정보**(카테고리·이름·브랜드·규격·단위), **옵션(SKU) = 재고 단위**(색상·호수·사이즈별 가격·안전재고·판매 상태·재고). 재고·판매는 모두 옵션을 가리킨다
- 옵션이 없는 상품도 기본 옵션 1개(옵션명 NULL)를 가진다 — 화면에서는 숨긴다
- 코드: 상품 `{카테고리코드}-{4자리}`(예: `CLR-0001`, `category.last_product_seq`), 옵션 `{상품코드}-{2자리}`(예: `CLR-0001-01`, `product.last_sku_seq`), 기본 옵션은 상품코드 그대로. 자동 채번 + 수동 입력 허용, 삭제 후에도 재사용 안 함
- 판매 이력이 있으면 삭제 대신 옵션을 `STOPPED`(판매중지) 권장. 삭제는 논리 삭제
- `purchase_price`(매입가)는 ADMIN만 조회 가능 (API 응답에서 제외)

### 3.3 inventory / inventory_transaction (재고)
- **현재고는 `inventory.quantity` 한 곳**에서 관리, 모든 변동은 `inventory_transaction` 에 이력 1건 이상 남김
- 재고 변경은 반드시 `SELECT ... FOR UPDATE` 로 행 잠금 후 갱신 → 동시 판매 확정 시 음수 재고 방지
- `CHECK (quantity >= 0)` 로 DB 차원에서도 음수 차단, 부족 시 409 `INSUFFICIENT_STOCK`
- 옵션 생성 시 `inventory` 행(수량 0)을 함께 생성 (옵션당 1행)

### 3.4 customer (거래처 = 미용실)
- `owner_phone`(대표 휴대폰)은 개인정보 → 목록 화면/로그/감사로그에서 마스킹 (`010-****-5678`), 상세 화면에서 권한자만 원문
- `business_no`(사업자번호)는 형식 검증(10자리) + 중복 경고
- 거래 이력이 있으면 삭제 대신 `INACTIVE`

### 3.5 sales_order / sales_order_item (판매)
- 상태 전이: `DRAFT → CONFIRMED → CANCELED`, `DRAFT → (삭제)`. 그 외 전이는 409 `INVALID_ORDER_STATUS`
- `CONFIRMED` 시점에 재고 차감(`SALE_OUT`), `CANCELED` 시 재고 복원(`SALE_CANCEL_IN`)
- 품목에 `sku_id` 와 `product_name_snapshot`·`option_name_snapshot`·`unit_price` 를 저장 → 상품명/옵션명/가격이 바뀌어도 과거 명세서가 변하지 않음
- `order_no` 채번: `SO-{yyyyMMdd}-{일련번호 4자리}` (`doc_sequence` 테이블 `INSERT ... ON CONFLICT DO UPDATE RETURNING` 으로 원자적 채번)
- `total_amount` = Σ `amount` (서버에서 계산, 클라이언트 값 신뢰 안 함)

### 3.6 login_history / audit_log (로그)
- 접속기록: 로그인 성공/실패/잠금/로그아웃, **최소 1년 보관** (ISMS 2.9.4, 개인정보 안전성 확보조치 기준)
- 감사로그: 등록/수정/삭제/확정/취소/재고조정/권한 변경 등 중요 행위. 앱 계정은 **INSERT/SELECT만** 가능하도록 권한 분리(위변조 방지) — T08-01 V7, 기록 규칙은 `docs/menus/M09-system.md` 1.1
- 보관기간 경과분 정리 배치는 Phase 8에서 구현

### 3.7 spring_session / spring_session_attributes (로그인 세션, T11-01)
- Spring Session JDBC 공식 스키마 그대로(V9) — 이름·타입을 바꾸지 않는다. 세션 1건 = 로그인 1건, 속성에 로그인 사용자(`LoginUser`, 비밀번호 없음)
- 만료 행은 앱이 1분마다 삭제, 로그아웃·강제 종료 시 즉시 삭제 (속성은 FK CASCADE). 명세: `docs/tables/spring_session.md`

---

## 4. 인덱스 계획 (초안)

| 테이블 | 인덱스 | 용도 |
|---|---|---|
| product | `(category_id)` 부분 인덱스, `product_name` (pg_trgm 검토) | 목록 필터, 이름 검색 |
| product_sku | `(product_id, lower(option_name))` 부분 유일 | 상품 내 옵션명 중복 방지, 상품별 옵션 조회 |
| customer | `salon_name`, `region` | 검색 |
| sales_order | `(customer_id, order_date DESC)`, `(order_date, status)` | 거래처 이력, 기간 조회 |
| sales_order_item | `(sku_id)` | 옵션별 판매 집계 |
| inventory_transaction | `(sku_id, created_at DESC)` | 재고 이력 |
| login_history | `(created_at)`, `(user_id, created_at)` | 접속기록 조회/정리 |
| audit_log | `(created_at)`, `(target_type, target_id)` | 감사 조회 |

> `pg_trgm` 등 확장(extension) 사용은 스키마 변경으로 보고 별도 승인.

---

## 5. 마이그레이션 계획 (Flyway 승인 시)

| 버전 | 파일 | Task |
|---|---|---|
| V1 | `V1__create_schema.sql` (스키마 권한 설정 — `mirae` 스키마 자체는 Flyway 가 `spring.flyway.schemas` 로 생성) | T00-04 ✅ |
| V2 | `V2__create_app_user_and_login_history.sql` (password_history 포함) | T01-01 |
| V3 | `V3__create_product_and_category.sql` (product_category·product·product_sku) | T03-01 |
| V4 | `V4__create_customer.sql` | T04-01 |
| V5 | `V5__create_inventory.sql` | T05-01 |
| V6 | `V6__create_sales_order.sql` (doc_sequence 포함) | T06-01 |
| V7 | `V7__create_audit_log.sql` | T08-01 |
| V8 | `V8__create_receipt.sql` (수금 + 감사 로그 대상 종류 `RECEIPT`) | T09-01 |
| V9~ | 예정 없음 — 거래처별 특별 단가는 취소(2026-12-09, 테이블 만들지 않음) | - |
