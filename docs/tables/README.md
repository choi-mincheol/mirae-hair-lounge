# 테이블 명세서 · DDL (생성된 테이블)

> - **실제로 생성된 테이블**마다 파일 하나(`{테이블명}.md`)로 **테이블 명세 + DDL** 을 남긴다. (2026-12-01 사용자 지시)
> - 새 테이블을 만드는 task 는 마이그레이션 SQL 과 함께 이 폴더의 문서를 반드시 추가한다. 빠지면 `TableDocsCoverageTest` 가 빌드를 실패시킨다.
> - 테이블을 변경(컬럼 추가 등)하면 해당 문서의 명세·DDL·변경 이력을 함께 고친다.
> - 문서 간 관계
>   - `../08-table-spec.md`: 전체 테이블 **설계 기준**(아직 만들지 않은 테이블 포함)
>   - 이 폴더: **생성된 테이블의 확정 명세와 DDL** (마이그레이션 SQL 과 같은 내용)
>   - 실제 DDL 원본: `src/main/resources/db/migration/V{번호}__*.sql` — 문서와 다르면 마이그레이션이 기준이며 문서를 고친다

## 테이블 목록

| # | 테이블 | 한글명 | 구분 | 마이그레이션 | Task | 문서 |
|---|---|---|---|---|---|---|
| 1 | `app_user` | 사용자 | 인증 | V2 | T01-01 | [app_user.md](app_user.md) |
| 2 | `password_history` | 비밀번호 이력 | 인증 | V2 | T01-01 | [password_history.md](password_history.md) |
| 3 | `login_history` | 접속기록 | 로그 | V2 | T01-01 | [login_history.md](login_history.md) |
| 4 | `product_category` | 상품 카테고리 | 상품 | V3 | T03-01 | [product_category.md](product_category.md) |
| 5 | `product` | 상품 (공통 정보) | 상품 | V3 | T03-01 | [product.md](product.md) |
| 6 | `product_sku` | 상품 옵션 (재고 단위) | 상품 | V3 | T03-01 | [product_sku.md](product_sku.md) |
| 7 | `customer` | 거래처(미용실) | 거래처 | V4 | T04-01 | [customer.md](customer.md) |
| 8 | `inventory` | 현재고 | 재고 | V5 | T05-01 | [inventory.md](inventory.md) |
| 9 | `inventory_transaction` | 재고 변동 이력 (원장, 앱 수정·삭제 불가) | 재고 | V5 | T05-01 | [inventory_transaction.md](inventory_transaction.md) |
| 10 | `doc_sequence` | 문서번호 채번 | 공통 | V6 | T06-01 | [doc_sequence.md](doc_sequence.md) |
| 11 | `sales_order` | 판매 | 판매 | V6 | T06-01 | [sales_order.md](sales_order.md) |
| 12 | `sales_order_item` | 판매 품목 | 판매 | V6 | T06-01 | [sales_order_item.md](sales_order_item.md) |
| 13 | `audit_log` | 감사 로그 (로그, 앱 수정·삭제 불가) | 로그 | V7 | T08-01 | [audit_log.md](audit_log.md) |
| 14 | `receipt` | 수금 (미수금은 계산) | 수금 | V8 | T09-01 | [receipt.md](receipt.md) |
| 15 | `spring_session` | 로그인 세션 (Spring Session 공식 스키마) | 인증 | V9 | T11-01 | [spring_session.md](spring_session.md) |
| 16 | `spring_session_attributes` | 로그인 세션 속성 | 인증 | V9 | T11-01 | [spring_session_attributes.md](spring_session_attributes.md) |

## 공통 규칙 (상세: `../08-table-spec.md` 0장)

| 항목 | 규칙 |
|---|---|
| 스키마 | 모든 테이블은 `mirae` 스키마 (소유자 `mirae_owner`) |
| 식별자 | `BIGINT GENERATED ALWAYS AS IDENTITY` — 앱이 직접 지정 불가 |
| 일시 | `TIMESTAMPTZ` (DB 는 UTC 저장, 화면은 Asia/Seoul) |
| 코드값 | `VARCHAR(n)` + `CHECK` — Java enum 이름과 동일한 대문자 영문 |
| 제약 이름 | `pk_{테이블}`, `uk_{테이블}_{컬럼}`, `fk_{테이블}_{대상}`, `ck_{테이블}_{컬럼}`, `idx_{테이블}_{용도}` (예외: `spring_session*` 은 라이브러리 공식 스키마 이름 그대로) |
| 권한 | 앱 계정(`mirae_app`)은 DML 만 (V1 기본 권한). 로그 테이블·재고 이력(원장)은 `UPDATE`·`DELETE` 회수 |
| 코멘트 | 모든 테이블·컬럼에 한글 `COMMENT ON` |

## 문서 양식

각 테이블 문서는 다음 순서로 쓴다: **개요 → 컬럼 명세 → 제약조건 → 인덱스 → 권한 → DDL → 변경 이력**
