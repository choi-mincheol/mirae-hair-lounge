# M03. 상품 관리

| 항목 | 내용 |
|---|---|
| 화면 | `/products` (목록 + 등록/수정 모달), `/products/categories` |
| 권한 | 조회: 로그인 / 등록·수정·삭제: ADMIN (URL 규칙 + `@PreAuthorize` 이중 방어, 2026-12-03 승인) |
| 관련 Task | T03-01 ~ T03-04, (추천) T09-02 |

## 0. 상품 구조 — 상품 + 옵션 2단 (2026-12-03 사용자 결정)

같은 염모제라도 호수(6N·7N…)마다, 같은 가위라도 사이즈마다 **재고를 따로 센다**. 그래서 상품을 두 단계로 나눈다.

```
상품 (공통 정보: 카테고리·상품명·브랜드·규격·단위)          OO 염모제
 └ 옵션 = 재고 단위 (옵션명·코드·매입가·판매가·안전재고·상태)   CLR-0001-01  6N
                                                          CLR-0001-02  7N
상품 (옵션 없음)                                          커트 가위
 └ 기본 옵션 1개 (옵션명 없음, 화면에서 숨김)                 SCS-0001
```
- **재고·판매는 모두 옵션을 가리킨다.** 옵션이 없는 상품도 기본 옵션 1개가 있어 재고·판매 쪽은 구분할 필요가 없다
- 옵션 축은 1개(자유 입력)로 한다. 색상×용량 같은 조합은 `7N / 1000ml` 처럼 옵션명에 쓴다 (가벼운 운영 — 축 여러 개는 범위 밖)
- 코드: 상품 `{카테고리코드}-{4자리}`(`CLR-0001`), 옵션 `{상품코드}-{2자리}`(`CLR-0001-01`), 기본 옵션은 상품코드 그대로. 자동 채번 + 직접 입력, 삭제 후에도 재사용하지 않는다
- 상품코드·옵션 코드·카테고리 코드는 **등록 후 바꾸지 않는다** (판매 이력·명세서의 코드와 어긋나지 않게)
- 테이블: `docs/08-table-spec.md` 4장(`product_category`)·5장(`product`)·5-1장(`product_sku`)

## 1. 화면 구성
```
[상품 관리]                                              [+ 상품 등록]
카테고리[전체▼] 상태[판매중▼] 검색[상품명/코드/브랜드/옵션____] [조회]
┌──────────┬───────────────┬──────┬────────┬────────────┬────────┬──────┐
│ 상품코드 │ 상품명         │ 브랜드│ 규격   │ 판매가      │ 현재고 │ 옵션 │
├──────────┼───────────────┼──────┼────────┼────────────┼────────┼──────┤
│ ▼CLR-0001│ OO 염모제      │ OO   │ 80g    │ 9,000      │  35    │  3   │
│   ├ -01  │   6N           │      │        │ 9,000      │  12    │ 판매중│
│   ├ -02  │   7N           │      │        │ 9,000      │ 🔴 3   │ 판매중│
│   └ -03  │   8N           │      │        │ 9,000      │  20    │ 판매중│
│  SCS-0001│ 커트 가위 6인치 │ XX   │ 6.0inch│ 89,000     │ 🔴 2   │  -   │
└──────────┴───────────────┴──────┴────────┴────────────┴────────┴──────┘
```
- 상품 단위로 묶어 보여 주고(현재고는 옵션 합계, 판매가는 옵션 가격 범위), 펼치면 옵션별로 보인다
- 옵션 현재고가 안전재고 미만이면 빨간색 강조 (재고 메뉴와 동일 기준), 상품 행은 미달 옵션이 하나라도 있으면 강조
- 매입가 컬럼은 ADMIN 에게만 표시
- 등록 모달: 상품 정보 입력 → "옵션 있음" 체크 시 옵션 행 추가(옵션명·가격·안전재고), **[모든 옵션에 같은 가격 적용]** 버튼

### 화면 구현 (T03-04 확정)
| 항목 | 내용 |
|---|---|
| 주소 | `/products` 상품 관리, `/products/categories` 카테고리 관리 — 로그인한 사용자 모두 조회, 사이드바 메뉴 "상품 관리" |
| 역할별 노출 | 등록 버튼·관리 칸·대화상자는 관리자 HTML 에만 그린다(`sec:authorize`). 매입가 칸은 API 가 매입가를 보낼 때(관리자)만 |
| 목록 | 상품 행: 상품코드·상품명(옵션 수 표시)·카테고리·브랜드·규격·판매가(옵션 가격 범위)·안전재고(옵션 없는 상품만)·상태(판매중 / 판매중지 / 일부 중지 N). [▶] 로 옵션 행 펼치기 |
| 등록 | 상품 정보 + "옵션 있음" 체크 → 옵션 행 표(옵션명·매입가·판매가·안전재고, 행 추가·삭제, **첫 줄 가격을 모든 옵션에 적용**). 상품코드 비우면 자동. 화면도 옵션명 빈칸·중복(대소문자 무시)을 먼저 걸러낸다 |
| 상품 행 관리 | 수정(공통 정보, 코드 불변) · 가격 수정(옵션 없는 상품) · 옵션 추가 · 판매중지 / 전체 중지 / 판매 재개 · 삭제(확인 창) |
| 옵션 행 관리 | 수정(옵션명·가격·안전재고·표시 순서) · 판매중지 / 재개 · 삭제(마지막 옵션이면 상품 삭제 안내) |
| 옵션 없는 상품에 옵션 추가 | 대화상자에 "지금 옵션의 이름" 칸을 함께 보여 주고, 저장 시 기존 옵션 이름 붙이기(PUT) → 새 옵션 추가(POST) 순서로 보낸다 (서버 규칙: 옵션 2개 이상이면 모두 옵션명) |
| 카테고리 화면 | 순서·코드·이름·상품 수·사용 여부 표. 등록(코드 2~5자, 기본 순서 = 최대 + 10) · 수정(이름·순서·사용, 코드 불변) · 삭제(상품이 있으면 화면이 먼저 안내, 삭제한 상품 기록이 남아 409 면 [사용 안 함] 권유) |
| 현재고 | 재고 기능(T05)에서 칸 추가 (안전재고 미만 빨간색 강조 포함) |

### 기본 카테고리 (V3 초기 데이터)
파마약(PRM) / 염모제(CLR) / 리무버·클리너(RMV) / 파마기기(PMD) / 드라이·아이롱(DRY) / 가위·커트도구(SCS) / 소모품 — 롯드·캡·호일(SUP) / 기타(ETC)

## 2. 기능 목록

| ID | 기능 | 업무 규칙 |
|---|---|---|
| F-PRD-01 | 카테고리 관리 | 코드(영문 대문자 2~5자) 중복 409 `CATEGORY_CODE_DUPLICATED`, 이름 중복 409 `CATEGORY_NAME_DUPLICATED`, 코드는 등록 후 변경 불가, 상품이 연결된 카테고리(삭제된 상품 포함) 삭제 불가 409 `CATEGORY_IN_USE` — 숨기려면 사용 안 함, 정렬 순서 |
| F-PRD-02 | 상품 등록 | 상품 정보 + 옵션 1~100개를 한 번에. 옵션 없으면 기본 옵션 1개(옵션명 없음), 옵션이 2개 이상이면 모두 옵션명 필수·상품 안에서 중복 불가(대소문자 무시) 409 `PRODUCT_OPTION_DUPLICATED`. 코드 미입력 시 자동 채번, 상품코드·옵션 코드 중복 409 `PRODUCT_CODE_DUPLICATED`. 판매가 ≥ 0, 안전재고 ≥ 0. **옵션마다 재고 행(0개) 동시 생성** (T05-01 이후) |
| F-PRD-03 | 상품 목록/검색 | 키워드(상품명·상품코드·브랜드·옵션명·옵션 코드 부분일치), 카테고리, 상태(판매중 옵션이 있는 상품 / 모두 중지된 상품) 필터, 상품 단위 페이징, 논리삭제 제외 |
| F-PRD-04 | 상품 상세/수정 | 상품 공통 정보 PUT 전체 수정(코드 제외). 옵션은 하위 자원으로 추가·수정·삭제. 가격 변경은 과거 판매에 영향 없음(판매 품목에 단가·옵션명 스냅샷) |
| F-PRD-05 | 판매중지/재개 | 옵션별 `PATCH {"status":"STOPPED"}`, 상품 전체는 상품에 `PATCH` (모든 옵션에 적용) — 판매 등록 자동완성에서 제외 |
| F-PRD-06 | 상품·옵션 삭제 | 논리 삭제. 재고 > 0 이면 409 `PRODUCT_HAS_STOCK` (먼저 조정 필요). 마지막 남은 옵션은 옵션만 삭제할 수 없다 409 `PRODUCT_SKU_REQUIRED` (상품을 삭제) |
| F-PRD-07 | ~~(추천) 거래처별 특별 단가~~ **취소** | 2026-12-09 사용자 결정 — 거래처 × 상품마다 등록·관리하는 부담이 커서 취소, 대신 판매 등록 화면에 지난번 판매 단가 표시(T09-07) — M05 F-SAL-07 |
| F-PRD-08 | 상품 목록 CSV 다운로드 | T09-04b — 지금 조회된 조건(검색어·카테고리·상태·정렬)으로 **옵션 1개 = 1줄**, 사유 필수, 감사 로그 `DOWNLOAD`·`PRODUCT`, **매입가 칸은 관리자 파일에만**, 상품 메모 제외 (공통 규칙 M09 1.4, 3.3) |

## 3. API 상세

### 3.1 카테고리 (T03-01 구현)

| 메서드 | URI | 동작 | 성공 | 권한 |
|---|---|---|---|---|
| GET | `/api/v1/product-categories?active=true` | 목록 — **배열**(페이지 없음, 정렬 순서 → 이름), `active=true` 면 사용 중만 | 200 | 로그인 |
| GET | `/api/v1/product-categories/{categoryId}` | 상세 | 200 | 로그인 |
| POST | `/api/v1/product-categories` | 등록 | 201 + Location | ADMIN |
| PUT | `/api/v1/product-categories/{categoryId}` | 이름·정렬 순서·사용 여부 수정 (코드 제외) | 200 | ADMIN |
| DELETE | `/api/v1/product-categories/{categoryId}` | 삭제 (연결된 상품 없을 때만, 실제 삭제) | 204 | ADMIN |

- 목록을 배열로 주는 이유: 카테고리는 10개 안팎이고 등록 화면 선택 목록으로 쓰인다 (공통 페이지 규칙의 예외, 2026-12-03 사용자 결정)

```json
POST /api/v1/product-categories
{ "categoryCode": "TRT", "categoryName": "트리트먼트", "sortOrder": 80 }

PUT /api/v1/product-categories/9
{ "categoryName": "트리트먼트·앰플", "sortOrder": 80, "active": true }

응답 (상세·목록 항목)
{ "categoryId": 9, "categoryCode": "TRT", "categoryName": "트리트먼트", "sortOrder": 80, "active": true,
  "productCount": 0, "createdAt": "...", "updatedAt": "..." }
```
| 필드 | 검증 |
|---|---|
| categoryCode | 필수(등록만), 영문 대문자 2~5자 |
| categoryName | 필수, 1~50자 (앞뒤 공백 제거) |
| sortOrder | 필수, 0 ~ 9,999 |
| active | 필수(수정만) |
- `productCount`: 삭제되지 않은 상품 수 (화면에서 삭제 가능 여부 안내용)

### 3.2 상품 (T03-02: 목록·상세·등록 / T03-03: 수정·판매상태·삭제·옵션 — 구현)

| 메서드 | URI | 동작 | 성공 |
|---|---|---|---|
| GET | `/api/v1/products?keyword=&categoryId=&status=&page=&size=&sort=` | 목록/검색 (상품 단위 페이지, 각 상품에 옵션 목록 포함) | 200 |
| GET | `/api/v1/products/{productId}` | 상세 (옵션 포함) | 200 |
| POST | `/api/v1/products` | 상품 + 옵션 등록 | 201 |
| PUT | `/api/v1/products/{productId}` | 공통 정보 수정 | 200 |
| PATCH | `/api/v1/products/{productId}` | 모든 옵션 판매중지/재개 | 200 |
| DELETE | `/api/v1/products/{productId}` | 상품(과 옵션) 논리 삭제 | 204 |
| POST | `/api/v1/products/{productId}/skus` | 옵션 추가 | 201 |
| PUT | `/api/v1/products/{productId}/skus/{skuId}` | 옵션 수정 (옵션명·가격·안전재고·순서) | 200 |
| PATCH | `/api/v1/products/{productId}/skus/{skuId}` | 옵션 판매중지/재개 | 200 |
| DELETE | `/api/v1/products/{productId}/skus/{skuId}` | 옵션 논리 삭제 | 204 |
| POST | `/api/v1/product-exports` | 상품 목록 CSV 다운로드 (T09-04b — 3.3, 로그인 사용자) | 200 `text/csv` |

#### POST `/api/v1/products`
```json
{
  "productCode": null,
  "categoryId": 2,
  "productName": "OO 염모제",
  "brand": "OO코스메틱",
  "spec": "80g",
  "unit": "EA",
  "memo": null,
  "skus": [
    { "skuCode": null, "optionName": "6N", "purchasePrice": 6000, "salePrice": 9000, "safetyStock": 5 },
    { "skuCode": null, "optionName": "7N", "purchasePrice": 6000, "salePrice": 9000, "safetyStock": 10 }
  ]
}
```
→ `201 Created`, `Location: /api/v1/products/15`, 본문: 상품 상세(옵션 포함, `CLR-0001`, `CLR-0001-01`, `CLR-0001-02`)
- 옵션 없는 상품: `"skus": [ { "optionName": null, "salePrice": 89000, ... } ]` (1개) → 옵션 코드 = 상품코드

응답 (상세·목록 항목, T03-02)
```json
{ "productId": 15, "productCode": "CLR-0001", "categoryId": 2, "categoryCode": "CLR", "categoryName": "염모제",
  "productName": "OO 염모제", "brand": "OO코스메틱", "spec": "80g", "unit": "EA", "memo": null,
  "createdAt": "...", "updatedAt": "...",
  "skus": [ { "skuId": 31, "skuCode": "CLR-0001-01", "optionName": "6N", "purchasePrice": 6000, "salePrice": 9000,
              "safetyStock": 5, "status": "ON_SALE", "sortOrder": 0 } ] }
```
- `purchasePrice` 는 **관리자 응답에만** 있다 (일반 사용자 응답에서는 필드가 빠짐)
- 목록 `status`: `ON_SALE` = 판매중 옵션이 하나라도 있는 상품, `STOPPED` = 모든 옵션이 중지된 상품. `sort`: `productCode`(기본, 카테고리별로 모여 보임)·`productName`·`createdAt`
- 목록·상세 모두 삭제된 상품·옵션은 보이지 않는다. 판매가 범위·옵션 수는 화면이 `skus` 로 계산한다

등록 규칙 (T03-02 확정)
- 사용 안 함 카테고리에는 등록할 수 없다 → 400 `errors[].field=categoryId`
- 옵션이 2개 이상이면 옵션명이 빈 옵션 → 400 `errors[].field=skus[i].optionName`. 옵션명 비교는 앞뒤 공백 제거 후 대소문자 무시
- 자동 채번은 직접 입력·삭제된 코드와 겹치는 번호를 건너뛴다. 상품코드 채번 번호는 카테고리(`last_product_seq`), 옵션 순번은 상품(`last_sku_seq`)에 저장해 이어서 쓴다
- 비운 매입가·안전재고는 0, 빈 브랜드·규격·메모는 null
- 옵션별 재고 행(0개) 생성은 재고 테이블이 생기는 **T05-01** 에서 등록 처리에 붙인다

#### 수정 · 판매상태 · 삭제 · 옵션 (T03-03 확정)
```json
PUT /api/v1/products/15            { "categoryId": 2, "productName": "OO 염모제", "brand": "OO", "spec": "80g", "unit": "EA", "memo": null }
PATCH /api/v1/products/15          { "status": "STOPPED" }      // 모든 옵션 (재개는 "ON_SALE")
POST /api/v1/products/15/skus      { "skuCode": null, "optionName": "9N", "purchasePrice": 6000, "salePrice": 9000, "safetyStock": 5 }
PUT /api/v1/products/15/skus/31    { "optionName": "6N", "purchasePrice": 6000, "salePrice": 9500, "safetyStock": 5, "sortOrder": 0 }
PATCH /api/v1/products/15/skus/31  { "status": "STOPPED" }
```
- 변경 API 는 모두 **갱신된 상품 상세**(옵션 포함)를 돌려준다 (삭제는 204). 옵션 추가는 `201` + `Location: /api/v1/products/15/skus/{skuId}`
- PUT 은 전체 수정 — 옵션 수정은 매입가·판매가·안전재고·정렬 순서 모두 필수, 옵션명만 비울 수 있다(상품의 유일한 옵션일 때)
- 상품코드·옵션 코드는 바뀌지 않는다. 사용 안 함 카테고리로 **옮길** 수는 없다(지금 카테고리가 사용 안 함이어도 그대로 두고 수정 가능)
- 옵션 추가: 옵션명 필수(400). 옵션명 없는 기본 옵션이 남아 있으면 409 `PRODUCT_OPTION_NAME_REQUIRED` — 기본 옵션에 이름을 먼저 붙인다. 코드는 `상품코드-(마지막 순번+1)`, 정렬은 맨 뒤
- 옵션 삭제: 마지막 남은 옵션은 409 `PRODUCT_SKU_REQUIRED`. 삭제된 옵션명은 다시 쓸 수 있고 코드는 다시 쓰이지 않는다
- 상품 삭제: 상품과 모든 옵션을 논리 삭제, 목록·상세에서 사라짐. 상품코드는 다시 쓰이지 않는다
- 같은 상품에 대한 변경은 상품 행을 잠그고 처리한다 (동시에 옵션 두 개를 지워도 "옵션 최소 1개" 유지)
- 재고 있는 상품·옵션 삭제 금지 409 `PRODUCT_HAS_STOCK` (T05-01 구현) — 재고 행을 잠근 뒤 확인, 문구에 남은 옵션 코드·수량. 먼저 재고 조정으로 0 개를 만든다
- 상품 등록·옵션 추가 때 옵션마다 재고 행(0개)이 함께 만들어진다 (T05-01)

| 필드 | 검증 |
|---|---|
| productCode | 선택, 영문대문자/숫자/하이픈 3~16자 |
| categoryId | 필수, 존재해야 함(404 `CATEGORY_NOT_FOUND`) |
| productName | 필수, 1~100자 |
| unit | 필수, `EA`(개)·`BOTTLE`(병)·`BOX`(박스)·`SET`(세트) |
| skus | 1~100개. 2개 이상이면 모두 optionName 필수 |
| skus[].skuCode | 선택, 영문대문자/숫자/하이픈 3~20자 |
| skus[].optionName | 1~50자 |
| skus[].purchasePrice, salePrice | 0 ~ 99,999,999 원 단위 정수 (판매가 필수, 매입가 선택 — 비우면 0) |
| skus[].safetyStock | 선택(비우면 0), 0 ~ 99,999 |

### 3.3 상품 목록 CSV (T09-04b, 2026-12-11 — 공통 규칙 M09 1.4)
| 항목 | 내용 |
|---|---|
| 요청 | `POST /api/v1/product-exports` 본문 `{keyword, categoryId, status, sort, reason:{type, text}}` — 목록과 같은 조건·정렬 (주소가 `/api/v1/products/**` 밖이라 상품 변경 규칙(ADMIN)에 걸리지 않음, 로그인 사용자 누구나) |
| 줄 | **옵션 1개 = 1줄** (재고·판매의 단위), 상품 순서는 목록과 같고 상품 안에서는 옵션 표시 순서. 삭제된 옵션 제외, 옵션이 없는 상품은 옵션 칸이 빈 한 줄. 최대 2만 줄(넘으면 400 `keyword` "검색 조건을 좁혀 주세요") |
| 칸 | 카테고리, 상품코드, 상품명, 브랜드, 규격, 단위(개·병·박스·세트), 옵션 코드, 옵션명(이름 없는 기본 옵션은 `(기본)`), 옵션 상태(판매중·판매중지), 판매가, 안전재고 + **관리자만 마지막에 매입가** (일반 사용자 파일에는 칸 자체가 없음 — 목록 API 와 같은 규칙). 상품 메모는 넣지 않는다 |
| 파일 | `상품목록_yyyyMMdd.csv` (한국 날짜), 감사 로그 `DOWNLOAD`·`PRODUCT`, 조건에 관리자면 `purchasePrice: "포함"` |
| 화면 | 상품 목록 [CSV 다운로드] (모든 사용자) → 사유 대화상자 (`fragments/export-dialog`) |

### 오류 코드
`CATEGORY_NOT_FOUND`(404), `CATEGORY_CODE_DUPLICATED`(409), `CATEGORY_NAME_DUPLICATED`(409), `CATEGORY_IN_USE`(409) — T03-01
`PRODUCT_NOT_FOUND`(404), `PRODUCT_CODE_DUPLICATED`(409), `PRODUCT_OPTION_DUPLICATED`(409) — T03-02
`PRODUCT_SKU_NOT_FOUND`(404), `PRODUCT_SKU_REQUIRED`(409), `PRODUCT_OPTION_NAME_REQUIRED`(409) — T03-03 / `PRODUCT_HAS_STOCK`(409) — T05-01

## 4. 테스트 시나리오
| # | 시나리오 | 기대 |
|---|---|---|
| C1 | ADMIN 카테고리 등록 | 201 + Location |
| C2 | 카테고리 코드·이름 중복 | 409 |
| C3 | 상품이 연결된 카테고리 삭제 | 409 `CATEGORY_IN_USE` |
| C4 | USER 카테고리 등록·수정·삭제 | 403 (URL 규칙 단계) |
| 1 | ADMIN 상품 등록 (옵션 3개) | 201 + Location, 옵션 코드 `-01`~`-03`, 옵션마다 재고 0 행 생성 |
| 2 | USER 상품 등록 | 403 |
| 3 | 상품코드·옵션 코드 중복 | 409 |
| 4 | 코드 미입력 | 자동 채번 (CLR-0001 → CLR-0002), 옵션 없는 상품은 옵션 코드 = 상품코드 |
| 5 | 판매가 음수 | 400, `errors[].field=skus[0].salePrice` |
| 6 | USER 상품 조회 | 응답에 purchasePrice 없음 |
| 7 | 키워드 `7N` 검색 | 옵션명 일치 상품 포함, 삭제 상품 제외 |
| 8 | 재고 있는 옵션·상품 삭제 | 409 (T05-01 — 재고 테이블 생성 후) |
| 9 | 정렬 파라미터에 허용되지 않은 컬럼 | 400 (SQL Injection 방지) |
| 10 | 같은 상품에 옵션명 `7N`/`7n` | 409 `PRODUCT_OPTION_DUPLICATED` |
| 11 | 마지막 옵션만 삭제 | 409 `PRODUCT_SKU_REQUIRED` |
| 12 | 옵션명 없는 기본 옵션이 있는 상품에 옵션 추가 | 409 `PRODUCT_OPTION_NAME_REQUIRED` → 기본 옵션에 이름 붙인 뒤 추가 201 |
| 13 | 상품 삭제 후 같은 카테고리에 새 상품 | 삭제된 코드 다음 번호 (재사용 안 함) |
| S1 | 일반 사용자 상품·카테고리 화면 | 200, 등록 버튼·관리 칸·대화상자가 HTML 에 없음 (T03-04) |
| S2 | 관리자 화면 → 조회 → 등록·옵션 추가·수정·판매중지·삭제 | 화면의 CSRF 토큰 하나로 모두 통과 (실제 서버 테스트, T03-04) |
