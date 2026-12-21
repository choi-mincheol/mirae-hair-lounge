# 11. 공통 부품 정리 계획 (화면·서버 중복 코드)

> 작성: 2026-12-11 — 사용자 지시 ("공통으로 사용할 수 있을 만한 걸 뽑아서 공통으로 만들어서 관리 — 한 번 작업으로 수정되게", "찾아서 할 만한 계획 문서로 남겨놔")
> 상태: **T10-02 완료** (2026-12-16 — [작업 기록](tasks/T10-02.md)), **T10-03 완료** (2026-12-17 — [작업 기록](tasks/T10-03.md)), **T10-04 완료** (2026-12-17 — [작업 기록](tasks/T10-04.md)) — 정리 계획 전부 끝. 각 task 는 시작할 때 계획·변경 대상 파일을 다시 보여 주고 승인을 받는다 (CLAUDE.md 규칙 6)
> 로드맵: [07-roadmap.md](07-roadmap.md) Phase 10 — T10-02 · T10-03 · T10-04

## 1. 왜 하나

- 같은 동작(쪽 넘기기, 날짜 처리, 조회 기간 검사 등)이 화면·서비스마다 복사돼 있어, 고칠 때 여러 곳을 같이 고쳐야 하고 한 곳을 빠뜨리기 쉽다.
  - 실제 사례: 검색 줄을 공통 규칙으로 맞춘 뒤 사용 설명서 그림의 검색 줄을 빠뜨림 → 설명서가 화면 조각을 불러오게 바꿔 해결 (T10-01 10장, `aac09bd`)
- 공통 부품으로 옮기면 **한 번 고쳐 모든 화면에 반영**되고, 새 메뉴는 부품을 연결만 하면 된다.
- 원칙: **화면·동작은 그대로** 두고 옮기는 정리(refactor). 동작이 바뀌는 부분(아래 T10-03 일시 표시)은 따로 표시하고 사용자가 고른다.

## 2. 이미 공통인 것 (다시 만들지 않음)

| 부품 | 위치 |
|---|---|
| 서버 호출 (CSRF·오류 처리) | `static/js/common/api.js` |
| 알림 | `static/js/common/notify.js` |
| CSV 다운로드 사유 대화상자 | `static/js/common/download.js` + `templates/fragments/export-dialog.html` |
| 자동완성 | `static/js/common/autocomplete.js` |
| 요소 만들기·오류 표시·숫자·빈 줄·대화상자 닫기 | `static/js/common/ui.js` (`window.ui`) |
| 화면 골격 (머리·상단 바·메뉴·스크립트) | `templates/fragments/layout.html` |
| 검색 줄 모양 (칸 크기·버튼 오른쪽 끝) | `static/css/app.css` `.toolbar` 규칙, 설명서는 `th:fragment="search"` 를 불러옴 |
| 검색어 LIKE 특수문자 처리 | `global/common/LikePattern` |
| 정렬 컬럼 화이트리스트 | `SortColumn` 을 구현한 enum (`*SortColumn`) |
| 한국 시간 하루 범위 | `BusinessTime` |
| 페이지 응답 | 공통 페이지 응답 (`content`·`page`·`size`·`totalElements`·`totalPages`) |

## 3. 정리 대상 (2026-12-11 소스 조사 결과)

### T10-02 목록 화면 기본 동작 + 쪽 넘기기 줄 (우선순위 1) — ✅ 완료 (2026-12-16)

> 결과: 공통 조각 `fragments/list.html :: pagination` + `static/js/common/list-page.js`(`window.listPage.attach` — `scripts` 조각이 자동 로드), 쪽 안내 id 는 `page-info` 로 통일, 가드 `ListPageGuardTest`. "마지막 쪽이 비면 앞 쪽으로" 는 10개 화면 모두에 적용 (사용자 승인 — 이전에는 4개 화면만). 아래 표는 착수 전 조사 기록

| 항목 | 지금 | 바꾼 뒤 |
|---|---|---|
| 쪽 넘기기 줄 마크업 `[이전] 1 / 3 페이지 [다음]` | 같은 마크업이 **10개 화면**에 복사 | 공통 조각 하나 (예: `fragments/list.html :: pagination`) |
| `renderPagination` (현재 쪽/전체 쪽·총 건수, 이전/다음 비활성) | **10개 JS** 에 복사 (총 건수 단위 글자만 다름 — "개 옵션", "건" 등) | 공통 JS 한 함수, 단위 글자는 인자로 |
| [조회]·[초기화]·[이전]·[다음] 이벤트 연결, 조회 시 첫 쪽으로 | 10개 JS 에 같은 모양으로 반복 | 공통 JS 가 연결, 화면은 "검색 조건 읽기 / 초기값 되돌리기 / 불러오기" 함수만 넘김 |
| 마지막 쪽이 비면(삭제 등) 앞 쪽으로 다시 불러오기 | 상품·거래처·재고 등에 같은 코드 | 공통 JS 안으로 |

- 대상 화면 (10): `inventory/inventories`, `inventory/transactions`, `product/products`, `customer/customers`, `sales/orders`, `receivable/receivables`, `receivable/receipts`, `user/admin-users`, `system/audit-logs`, `system/login-histories` (템플릿 + JS)
- 새 파일(예정): `static/js/common/list-page.js` (또는 `ui.js` 확장 — 착수 때 결정), 쪽 넘기기 조각
- 주의: 판매 목록·수금 내역은 조회 조건을 주소(`?from=...`)에도 남긴다 — 이 동작은 화면 쪽에 그대로 둔다
- 가드(예정): 화면 JS 에 `function renderPagination` 이 다시 생기면 실패, 목록 템플릿의 쪽 넘기기 줄은 공통 조각만 (`ToolbarMarkupTest` 확장 또는 새 테스트)

### T10-03 날짜 도우미 · 일시 표시 (우선순위 2) — ✅ 완료 (2026-12-17)

> 결과: `ui.js` 에 `toDateValue`·`today`·`recentDays`·`thisMonth`·`formatDateTime`·`formatDate`, 12개 화면 JS 의 사본 삭제(착수 때 확인으로 대시보드 `browserToday`·재고 현황 `formatDate` 추가), 가드 `DateHelperGuardTest`. 일시 모양은 **지금 그대로** (사용자 결정 2026-12-17 — 기록 화면만 초까지, 빈 값 `-`) → 화면에 보이는 모양 변화 없음. 아래 표는 착수 전 조사 기록

| 항목 | 지금 | 바꾼 뒤 |
|---|---|---|
| 날짜 칸 값 만들기 `toDateValue` (YYYY-MM-DD) | **6개 JS** 에 복사 | `ui` 공통 함수 |
| 오늘 날짜 `today` | 2개 JS (`receivable/receivables`, `sales/order-form`) | 공통 |
| 기본 기간 `setDefaultPeriod` | 5개 JS — **최근 N일** 3곳(재고 이력 30·접속기록 30·감사 로그 7), **이번 달 1일~말일** 2곳(판매 목록·수금 내역) | 공통 두 가지(`최근 N일`, `이번 달`) — 각 화면의 기간 값은 그대로 |
| 일시 표시 `formatDateTime` | 6개 JS, **모양이 조금씩 다름** (아래 표) | 공통 하나 + 초 표시 여부만 선택 |

일시 표시 현재 모양 (통일하면 바뀌는 부분 — **착수 때 사용자 결정 필요**):

| 화면 | 모양 | 값 없을 때 | 잘못된 값 |
|---|---|---|---|
| 거래처 상세, 재고 이력 | `2026-12-11 14:30` | `-` | 받은 그대로 |
| 사용자 관리 | `2026-12-11 14:30` | `-` | 검사 없음 (`NaN` 가능) |
| 판매 상세 | `2026-12-11 14:30` | 빈칸 | 받은 그대로 |
| 감사 로그, 접속기록 | `2026-12-11 14:30:15` (초까지 — 기록 화면) | `-` | 받은 그대로 |

- 추천안: 기본 `분까지`, 기록 화면(감사 로그·접속기록)만 `초까지`, 값 없으면 `-` 로 통일 (판매 상세 빈칸 → `-`, 사용자 관리 잘못된 값 검사 추가)
- 가드(예정): 화면 JS 에 `function toDateValue` / `function formatDateTime` 이 다시 생기면 실패

### T10-04 서버 — 조회 기간 검사 · 빈 글자 처리 (우선순위 2) — ✅ 완료 (2026-12-17)

> 결과: `global/common/SearchPeriod`(`check` — 비워 둘 수 있는 기간, `resolve` — 기본 기간 `recentDays`·`thisMonth`, 시각 범위 `startInclusive`·`endExclusive`), `global/util/Texts.blankToNull`(앞뒤 공백은 `strip` 으로 통일 — 사용자 결정 2026-12-17). 착수 때 확인으로 매출 통계의 "함께 입력" 검사와 거래처 지역 검색 2곳(`CustomerQueryService`·`CustomerExportService`)도 포함. 가드 `ServerCommonPartsGuardTest`. 오류 코드·문구·필드는 그대로 (기존 서비스 테스트 변경 없이 통과). 아래 표는 착수 전 조사 기록

| 항목 | 지금 | 바꾼 뒤 |
|---|---|---|
| 조회 기간 검사 (시작일 > 종료일 → 400, 최대 기간 초과 → 400) | **5개 서비스** 에 따로: `SalesOrderQueryService`·`ReceiptQueryService`·`InventoryHistoryQueryService` (최대 1년), `AuditLogQueryService`·`LoginHistoryQueryService` (최대 3개월, 기본 기간 계산 포함) | `global/common` 공통 부품 하나 (예: 기간 검사 + 기본 기간 채우기), 최대 기간은 호출하는 쪽이 넘김. 오류 문구·필드(`from`/`to`)도 한 곳 |
| `blankToNull` (빈 글자·공백 → null) | 똑같은 private 메서드가 **7개 파일**: `SalesOrderCommandService`·`LoginHistoryQueryService`·`ReceiptCommandService`·`ProductCommandService`·`InventoryCommandService`·`CustomerCommandService`·`AuditLogQueryService` | `global/common` 공통 유틸 하나 |

- 동작 변화 없음 (오류 코드 400·문구 그대로). 기존 서비스 테스트가 그대로 통과해야 하고, 공통 부품 자체 단위 테스트를 추가
- 판매일·수금일 입력 범위(1년 전~30일 후 등)는 "조회 기간" 이 아니라 업무 규칙이라 대상 아님

### 보류 (이득이 적음)

| 항목 | 이유 |
|---|---|
| 상태 표시 태그 `statusTag` (거래처·판매 2곳) | 2곳뿐이고 상태 종류가 메뉴마다 다름 — 3곳째 생길 때 공통화 |
| 대화상자 닫기 버튼·아래 버튼 줄 (닫기 14개, 버튼 줄 9곳) | 대화상자마다 내용이 달라 조각으로 빼도 줄어드는 코드가 적음. 닫기 동작은 이미 `ui.bindDialogClose` 공통 |

## 4. 진행 방법

1. 순서: **T10-02 → T10-03 → T10-04** (각각 따로 브랜치·커밋, 한 번에 하나)
2. 각 task 시작 때: 이 문서 확인 → 그 시점 소스로 대상 다시 확인(그사이 늘었을 수 있음) → 계획·변경 파일 승인
3. 새 의존성·DB 스키마·보안 설정 변경 **없음** (예정)
4. 검증: 기존 화면·서비스 테스트 그대로 통과 + 공통 부품 테스트 + 일부러 고장 내기 + 헤드리스 크롬으로 화면 확인(P-010) + 전체 빌드
5. 끝나면: `.claude/project/03-common-parts.md` 에 새 부품 사용법·본보기, `recipes/new-menu.md` 에 "목록 화면은 공통 부품 연결", 가드 테스트는 `00-harness.md` 표에 추가, 이 문서의 상태 갱신
