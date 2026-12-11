# 04. API 명세 (개요)

> 상세 요청/응답 필드는 각 메뉴 문서(`docs/menus/`)에 기술한다. 이 문서는 전체 목록과 공통 규칙이다.

## 1. 공통 규칙

| 항목 | 규칙 |
|---|---|
| Base URL | `/api/v1` |
| URI | 복수형 명사, kebab-case, 동사 금지 |
| 메서드 | 조회 GET / 생성 POST / 전체 수정 PUT / 부분 수정 PATCH / 삭제 DELETE |
| 성공 응답 | 조회 200, 생성 **201 + Location**, 본문 없는 성공 **204** |
| 오류 응답 | `application/problem+json` (ProblemDetail), 400/401/403/404/409/500 |
| 인증 | HttpOnly 쿠키(`MIRAE_AT`) — 상세 `02-architecture.md` 4장 |
| CSRF | 변경 요청에 `X-XSRF-TOKEN` 헤더 필수 |
| 날짜 | `yyyy-MM-dd`, 일시 ISO-8601 (`2026-11-27T10:15:30+09:00`) |
| 문자 인코딩 | UTF-8 |

### 목록 조회 공통 파라미터 / 응답
```
GET /api/v1/products?keyword=파마&categoryId=1&status=ON_SALE&page=0&size=20&sort=productName,asc
```
```json
{
  "content": [ { "productId": 1, "productCode": "PRM-0001", "productName": "OO 파마약 1제" } ],
  "page": 0,
  "size": 20,
  "totalElements": 135,
  "totalPages": 7
}
```
- `size` 최대 100. `sort` 는 API별 허용 컬럼 화이트리스트만 가능 (그 외 400)
- 구현 (T02-01): `global/common` — `PageRequest`(page·size 검증, offset), `PageResponse`, `Sort.parse`(허용 목록 enum `SortColumn` → 400 `INVALID_INPUT`, `errors[].field=sort`). Mapper XML 은 enum 값별 `<choose>` 로 컬럼명을 고른다 (`${}` 미사용)

---

## 2. 전체 API 목록

### 인증 / 계정 (M01)
| 메서드 | URI | 설명 | 성공 | 권한 |
|---|---|---|---|---|
| POST | `/auth/sessions` | 로그인 (세션 생성) | 201 + 쿠키 | 모두 |
| PUT | `/auth/sessions/current` | 토큰 재발급(회전) | 204 + 쿠키 | RT 보유 |
| DELETE | `/auth/sessions/current` | 로그아웃 | 204 | 로그인 |
| GET | `/users/me` | 내 정보 | 200 | 로그인 |
| PUT | `/users/me/password` | 내 비밀번호 변경 | 204 | 로그인 |

### 사용자 관리 (M02)
| 메서드 | URI | 설명 | 성공 | 권한 |
|---|---|---|---|---|
| GET | `/users` | 사용자 목록 | 200 | ADMIN |
| GET | `/users/{userId}` | 사용자 상세 | 200 | ADMIN |
| POST | `/users` | 사용자 등록 | 201 | ADMIN |
| PATCH | `/users/{userId}` | 이름/역할/상태 수정, 잠금 해제 | 200 | ADMIN |
| PUT | `/users/{userId}/password` | 비밀번호 초기화(임시 비밀번호 발급) | 200 | ADMIN |

### 상품 (M03)
| 메서드 | URI | 설명 | 성공 | 권한 |
|---|---|---|---|---|
| GET | `/product-categories` | 카테고리 목록 — **배열**(페이지 없음, 공통 목록 규칙의 예외: 10개 안팎·선택 목록용), `?active=true` | 200 | 로그인 |
| GET | `/product-categories/{categoryId}` | 카테고리 상세 | 200 | 로그인 |
| POST | `/product-categories` | 카테고리 등록 | 201 | ADMIN |
| PUT | `/product-categories/{categoryId}` | 카테고리 수정 | 200 | ADMIN |
| DELETE | `/product-categories/{categoryId}` | 카테고리 삭제(상품 없을 때) | 204 | ADMIN |
| GET | `/products` | 상품 목록/검색 | 200 | 로그인 |
| GET | `/products/{productId}` | 상품 상세 | 200 | 로그인 |
| POST | `/products` | 상품 등록 | 201 | ADMIN |
| PUT | `/products/{productId}` | 상품 공통 정보 수정 | 200 | ADMIN |
| PATCH | `/products/{productId}` | 모든 옵션 판매상태 변경(판매중지/재개) | 200 | ADMIN |
| DELETE | `/products/{productId}` | 상품 삭제(논리, 옵션 포함) | 204 | ADMIN |
| POST | `/products/{productId}/skus` | 옵션 추가 | 201 | ADMIN |
| PUT | `/products/{productId}/skus/{skuId}` | 옵션 수정 | 200 | ADMIN |
| PATCH | `/products/{productId}/skus/{skuId}` | 옵션 판매상태 변경 | 200 | ADMIN |
| DELETE | `/products/{productId}/skus/{skuId}` | 옵션 삭제(논리) | 204 | ADMIN |
| POST | `/product-exports` | 상품 목록 CSV 다운로드 — 본문 `{keyword, categoryId, status, sort, reason:{type, text}}`, 옵션 1개 = 1줄, **매입가 칸은 관리자 파일에만**, 2만 줄 초과 400, 감사 로그 `DOWNLOAD`·`PRODUCT` — T09-04b (M03 3.3, M09 1.4) | 200 | 로그인 (CSRF) |

> 상품 = 공통 정보, 옵션(SKU) = 재고 단위 (색상·호수·사이즈). 재고·판매는 옵션(`skuId`)을 가리킨다 — `docs/menus/M03-product.md` 0장
> 권한: 변경 요청(POST·PUT·PATCH·DELETE `/product-categories/**`, `/products/**`)은 URL 규칙에서도 ADMIN (2026-12-03 승인, T03-01)
> 목록(T03-02): `keyword`(상품명·상품코드·브랜드·옵션명·옵션 코드), `categoryId`, `status`(`ON_SALE` 판매중 옵션이 있는 상품 / `STOPPED` 모두 중지된 상품), `sort`(`productCode`·`productName`·`createdAt`, 기본 `productCode,asc`). 일반 사용자 응답에는 `purchasePrice` 필드가 없다
> 변경(T03-03): 모두 갱신된 상품 상세를 돌려준다(삭제 204, 옵션 추가 201 + `Location: /products/{productId}/skus/{skuId}`). 판매상태 본문 `{"status":"ON_SALE|STOPPED"}`

### 거래처 (M04)
| 메서드 | URI | 설명 | 성공 | 권한 |
|---|---|---|---|---|
| GET | `/customers` | 거래처 목록/검색 (`keyword`·`region`·`status`, 대표자명·휴대폰 마스킹) — T04-01 | 200 | 로그인 |
| GET | `/customers/{customerId}` | 거래처 상세 (휴대폰 마스킹, `?unmask=true` 원문 + 조회 기록) — T04-01 | 200 | 로그인 |
| POST | `/customers` | 거래처 등록 (코드 자동 채번 `C-0001`, 사업자번호 중복 409) — T04-01 | 201 | 로그인 |
| PUT | `/customers/{customerId}` | 거래처 전체 수정 (코드·상태 제외, 보내지 않은 항목은 지워짐) — T04-02 | 200 | 로그인 |
| PATCH | `/customers/{customerId}` | 상태 변경 `{"status":"INACTIVE"}` / `ACTIVE` — T04-02 | 200 | ADMIN (URL 규칙 + `@PreAuthorize`) |
| DELETE | `/customers/{customerId}` | 거래처 삭제(논리) — T04-02, 판매 이력(임시 저장·취소 포함) 있으면 409 `CUSTOMER_HAS_ORDERS` — T06-02 | 204 | ADMIN (URL 규칙 + `@PreAuthorize`) |
| POST | `/customer-exports` | 거래처 목록 CSV 다운로드 — 본문 `{keyword, region, status, sort, reason:{type, text}}`, **대표자명·휴대폰 마스킹 값만**, 주소·메모 없음, 2만 곳 초과 400, 감사 로그 `DOWNLOAD`·`CUSTOMER` — T09-04b (M04 4.3, M09 1.4) | 200 | 로그인 (CSRF) |
| GET | ~~`/customers/{customerId}/sales-orders`~~ | 거래처별 판매 이력 — **만들지 않음**: `GET /sales-orders?customerId=` 로 조회 (T06-02 사용자 결정) | — | — |

### 판매 (M05)
| 메서드 | URI | 설명 | 성공 | 권한 |
|---|---|---|---|---|
| GET | `/sales-orders` | 판매 목록 — T06-02: `keyword`·`customerId`·`status`·`from`·`to`(판매일, 최대 1년)·`sort`=`orderDate`(기본 최신순)·`orderNo`·`totalAmount`. 공통 페이지 응답 + `confirmedTotal`·`draftTotal`(조건 전체 합계) — 상세 M05 4.2 | 200 | 로그인 |
| GET | `/sales-orders/{orderId}` | 판매 상세(품목·처리자 이름 포함) — 404 `SALES_ORDER_NOT_FOUND` (T06-02) | 200 | 로그인 |
| POST | `/sales-orders` | 판매 등록 (DRAFT) — T06-01: 금액·합계·공급가액·세액은 서버 계산(요청 금액 무시), 판매번호 `SO-판매일-0001`, 판매일 1년 전~30일 후, 같은 옵션·같은 단가 줄 합산(단가 다르면 400), 단가 비우면 판매가. 404 거래처·옵션 없음 / 409 `CUSTOMER_INACTIVE`·`PRODUCT_SKU_STOPPED` (줄 위치는 `errors[].field` = `items[n].skuId`) — 상세 `docs/menus/M05-sales.md` 4.1 | 201 | 로그인 |
| PUT | `/sales-orders/{orderId}` | 판매 수정 (DRAFT만, 전체 교체, 판매번호 유지, 규칙은 등록과 같음) — 409 `INVALID_ORDER_STATUS` (T06-02) | 200 | 로그인 |
| PATCH | `/sales-orders/{orderId}` | 상태 변경 `{"status":"CONFIRMED"}`(DRAFT 만, 재고 차감) / `{"status":"CANCELED","cancelReason":"..."}`(CONFIRMED 만, 재고 복원) — T06-03: 409 `INVALID_ORDER_STATUS`·`CUSTOMER_INACTIVE`·`PRODUCT_SKU_STOPPED`·`INSUFFICIENT_STOCK`(부족 줄은 `errors[]` `items[n].quantity`), 403 USER 가 남의 판매 취소 — 상세 M05 4.3 | 200 | 로그인 (취소: USER 는 본인 등록 건) |
| DELETE | `/sales-orders/{orderId}` | 판매 삭제 (DRAFT만, 품목 함께) — 409 `INVALID_ORDER_STATUS` (T06-02) | 204 | 로그인 |
| POST | `/sales-order-exports` | 판매 목록 CSV 다운로드 — 본문 `{keyword, customerId, status, from, to, sort, reason:{type, text}}`, 응답 `text/csv`(BOM) 첨부 파일 + `X-Row-Count`. 기간 필수·1년·2만 건 초과 400, 기타 사유 비면 400 `reason.text`, 감사 로그 `DOWNLOAD` (실패 시 파일 없음) — T09-04 (M05 4.7, M09 1.4) | 200 | 로그인 (CSRF) |

| GET | `/customers/{customerId}/last-sale-prices?skuIds=` | 지난번 판매 단가 `[{skuId, unitPrice, orderDate, orderNo}]` — 그 거래처의 확정 판매 중 옵션별 최신 1건(같은 날이면 늦게 확정), 기록 없는 옵션은 빠짐. `skuIds` 반복 1~100개(없거나 초과 400), 거래처 없음·삭제 404 `CUSTOMER_NOT_FOUND` — T09-07 (판매 등록 화면 "지난번 n원") | 200 | 로그인 |

### 재고 (M06)
| 메서드 | URI | 설명 | 성공 | 권한 |
|---|---|---|---|---|
| GET | `/inventories` | 재고 현황 (옵션 단위, `keyword`·`categoryId`·부족 필터 `belowSafety=true`, 정렬 `skuCode`·`productName`·`quantity`) — T05-01. 응답에 판매가 `salePrice` 포함(매입가 없음, T06-04 판매 등록 자동완성용) | 200 | 로그인 |
| GET | `/inventories/{skuId}` | 옵션별 재고 (없거나 삭제 404 `INVENTORY_NOT_FOUND`) — T05-01 | 200 | 로그인 |
| GET | `/inventory-valuations/current` | 재고 금액 — 삭제되지 않은 옵션의 현재고 × 매입가 합계 `totalValue`, 재고 있는 옵션 수 `stockedSkuCount` (판매중지 포함) — T05-04 | 200 | ADMIN (`@PreAuthorize` + 서비스) |
| GET | `/inventory-transactions` | 입출고 이력 — `keyword`(상품명·상품코드·옵션명·옵션코드)·`skuId`·`txnType`·기간 `from`·`to`(`yyyy-MM-dd` 한국 날짜, 최대 1년), `page`·`size`, **최신순 고정**. 삭제된 옵션 이력 포함(`skuDeleted`), 부호 붙은 수량 `signedQuantity`·처리자 이름 — T05-03 | 200 | 로그인 |
| GET | `/inventory-transactions/{txnId}` | 이력 한 건 (등록 응답 `Location` 대상, 없으면 404 `RESOURCE_NOT_FOUND`) — T05-03 | 200 | 로그인 |
| POST | `/inventory-transactions` | 입고(`INBOUND`) / 조정(`ADJUST_IN`,`ADJUST_OUT`) 등록 — 본문 `skuId`·`txnType`·`quantity`(1~99,999)·`reasonCode`(조정 필수)·`supplierName`(입고만)·`memo`. 판매 유형 400, 옵션 없음·삭제 404, 초과 감소 409 `INSUFFICIENT_STOCK` — T05-02 | 201 | 입고: 로그인 / 조정: ADMIN (권한을 입력 검증보다 먼저 검사 → 일반 사용자 조정은 항상 403) |

### 대시보드 (M07)
| 메서드 | URI | 설명 | 성공 | 권한 |
|---|---|---|---|---|
| GET | `/dashboard-summaries/current` | 기준일 `baseDate`, 오늘·이번 달·전월 같은 기간 매출과 건수(확정 판매, 판매일 기준), 미확정 판매 수 `draftCount`, 재고 부족 수 `lowStockCount`(재고 화면 미달 필터와 같은 기준). **관리자만** 잠긴 계정 `lockedUserCount`·90일 미접속 `inactiveUserCount` (일반 사용자 응답에는 칸 없음) — T07-01 | 200 | 로그인 |
| GET | `/sales-statistics?from=&to=&groupBy=day\|product\|customer&limit=` | 매출 통계 `[{key, label, amount, count}]` — 확정 판매만. 기간 비우면 이번 달 1일~오늘, 한쪽만·시작일>종료일·1년 초과 400. `day` 는 판매 없는 날 0, `product`(옵션 합산)·`customer` 는 매출 큰 순 상위 `limit`(기본 5, 1~100). 허용 외 `groupBy` 400 — T07-01 | 200 | 로그인 |
| GET | `/repurchase-reminders` | 재구매 알림 "이번 주 연락할 미용실" `{baseDate, fromDate, totalCount, content:[{customerId, customerCode, salonName, salonTel, purchaseCount, avgIntervalDays, lastOrderDate, expectedDate, daysUntil, mainProductName}]}` — 최근 6개월 확정 판매, 구매일 2일 이상·거래중 거래처, 예상일 ≤ 기준일 + 7일, 마지막 구매 뒤 주문이 있으면 제외. 예상일 순 10곳 + 전체 수, `daysUntil` 음수 = 지남, 연락처는 매장 전화만 — T09-03 (M07 3.3) | 200 | 로그인 |

### 미수금 / 수금 (M08 — T09-01)
| 메서드 | URI | 설명 | 성공 | 권한 |
|---|---|---|---|---|
| GET | `/receivables?asOf=&keyword=&onlyOutstanding=&page=&size=&sort=` | 거래처별 미수금 현황 — 공통 페이지 응답 + `asOf`(적용 기준일, 없으면 오늘)·`salesTotal`·`receiptTotal`·`outstandingTotal`(조건 전체). 한 줄 `{customerId, customerCode, salonName, status, salesTotal, receiptTotal, outstanding(음수 = 선수금), lastReceiptDate}`. 잔액 = 기준일까지의 확정 판매 합계 - 기준일까지의 수금 합계 (취소 판매·삭제 수금은 날짜와 상관없이 제외). 판매나 수금이 있는 거래처만, `onlyOutstanding`(기본 true) 이면 잔액 ≠ 0 만. 정렬 `outstanding`(기본, 큰 순)·`salesTotal`·`lastReceiptDate`(수금 없는 거래처 맨 뒤)·`salonName` | 200 | 로그인 |
| GET | `/receipts?keyword=&customerId=&method=&from=&to=&page=&size=&sort=` | 수금 내역 — 공통 페이지 응답 + `amountTotal`(조건 전체). 한 줄 `{receiptId, customerId, customerCode, salonName, receiptDate, amount, method, memo, createdByName, createdAt}`. 삭제된 수금 제외, 시작일>종료일·1년 초과 400, 정렬 `receiptDate`(기본 최신순)·`amount` | 200 | 로그인 |
| GET | `/receipts/{receiptId}` | 수금 한 건 (등록 응답 Location 대상) — 없거나 삭제됨 404 `RECEIPT_NOT_FOUND` | 200 | 로그인 |
| POST | `/receipts` | 수금 등록 — 본문 `customerId`·`receiptDate`(1년 전~오늘, 밖이면 400)·`amount`(1~999,999,999,999 원 단위 정수)·`method`(`CASH`·`TRANSFER`·`CARD`·`ETC`)·`memo`(200자, 금융정보 금지). 삭제된 거래처 404, 거래중지 거래처 가능, 미수금보다 많아도 가능(선수금). 감사 로그 `CREATE · RECEIPT` | 201 + Location | 로그인 |
| DELETE | `/receipts/{receiptId}` | 수금 삭제(오입력 정정 — 논리 삭제, 수정 API 없음). 없거나 이미 삭제됨 404. 감사 로그 `DELETE · RECEIPT`. URL 규칙으로도 ADMIN (일반 사용자는 ID 형식이 틀려도 403) | 204 | ADMIN |

### 시스템 (M09)
| 메서드 | URI | 설명 | 성공 | 권한 |
|---|---|---|---|---|
| GET | `/audit-logs?from=&to=&loginId=&action=&targetType=&targetId=&page=&size=` | 감사 로그 목록 (공통 페이지 응답, 최신순 고정) `{auditId, createdAt, userId, loginId(기록 당시), userName(지금), action, targetType, targetId, detail(JSON 객체 — 대상·바뀐 항목 전→후·그 밖의 값), clientIp}`. 기간 비우면 최근 7일, 한쪽만·시작일>종료일·3개월 초과 400, 아이디는 정확히 일치, 허용 외 `action`·`targetType` 400. 수정·삭제 API 없음. URL 규칙으로도 ADMIN (일반 사용자는 입력이 틀려도 403) — T08-02 | 200 | ADMIN |
| GET | `/login-histories?from=&to=&loginId=&eventType=&clientIp=&page=&size=` | 접속기록 목록 (공통 페이지 응답, 최신순 고정) `{historyId, createdAt, userId, loginId, registered, userName(지금), eventType, failReason, clientIp, userAgent}`. **없는 아이디 시도(`registered=false`)는 `loginId` 를 가린 값**(`pa****`). 기간 비우면 최근 30일, 한쪽만·시작일>종료일·3개월 초과 400, 아이디·IP 정확히 일치, 허용 외 `eventType` 400. 수정·삭제 API 없음 — T08-02b | 200 | ADMIN |
| GET | `/login-histories/repeated-failures?from=&to=` | 반복 실패 계정 `[{loginId(없는 아이디는 가림), registered, failCount, ipCount, firstFailedAt, lastFailedAt, locked}]` — 기간 안 로그인 실패가 잠금 기준(`max-failed-attempts`) 이상인 아이디, 실패 많은 순 최대 20개. 기간 규칙은 목록과 같음 — T08-02b. 두 API 모두 URL 규칙으로도 ADMIN (일반 사용자는 입력이 틀려도 403) | 200 | ADMIN |
| GET | `/actuator/health` | 상태 확인 (로컬에서만) | 200 | 127.0.0.1 |
