# 02. 현재 코드 구조

> 주 독자: 이 저장소에서 코드를 작성하는 AI (사람 검토자도 같은 문서로 파악) · 기준: 지금 코드 (2026-12-17, T10-04 완료 시점)
> **언제 읽나**: 작업 시작 시 — 어디에 무엇이 있는지, 새 파일을 어디에 둘지
> **언제 고치나**: 새 패키지·주요 파일이 생기거나 옮겨질 때 — 코드와 같은 커밋에서. 목차: [README.md](README.md) · 갱신 규칙: [../harness/maintenance.md](../harness/maintenance.md)

```
com.hairlounge.mirae
├─ global/
│  ├─ common/    PageRequest · PageResponse · Sort · SortColumn · SortDirection   (목록 API 공통, T02-01) · LikePattern (검색어 이스케이프, T03-02) · BusinessTime (한국 날짜·시간대, T06-01) · SearchPeriod (조회 기간 검사·기본 기간·시각 범위, T10-04) · DownloadReason · ExportReasonRequest(사유 검사·다운로드 감사 상세) · CsvFile(CSV 응답 헤더 — T09-04)
│  ├─ config/    SecurityConfig(필터 체인·권한·CSRF·헤더, PRODUCT_MENU_APIS 변경=ADMIN, CUSTOMER_MENU_APIS 비활성·삭제=ADMIN, RECEIPT_MENU_APIS 수금 삭제=ADMIN, SYSTEM_MENU_APIS 전부 ADMIN) · AuthConfig(@ConfigurationProperties 등록 · 세션 쿠키 MIRAE_SID 속성 sessionCookieSerializer) · CompanyConfig(회사 정보 mirae.company.* 등록)
│  │             ClockConfig(Clock 빈)
│  │             devdb/ LocalDevDatabaseConfig·Starter·MiraeDatabaseBootstrap (local 전용 embedded DB)
│  ├─ audit/     AuditLogger(감사 로그 기록 — record 같은 트랜잭션 MANDATORY · recordSeparately 별도 트랜잭션) · AuditChanges(상세 만들기, 비밀 값 이름 차단)
│  │             AuditAction · AuditTargetType (DB CHECK 와 같은 값) · AuditLogMapper(insert · search · count) · AuditLogInsertParam   (T08-01, mapper/audit/AuditLogMapper.xml)
│  │             조회(T08-02): AuditLogQueryService(기간 기본 7일·최대 3개월) · AuditLogSearchCondition · AuditLogRow · AuditLogResponse(상세 JSON 객체)
│  ├─ util/      Masking (개인정보 마스킹 이름·휴대폰, 전화·사업자번호 하이픈 표시 — T04-01, 로그인 시도 아이디 loginId — T08-02b) · CsvWriter (BOM·RFC 4180·수식 주입 방지 — T09-04) · Texts (선택 입력 칸 정리 blankToNull — T10-04)
│  ├─ error/     ErrorCode · BusinessException · FieldErrorDetail · ProblemDetailFactory
│  │             GlobalExceptionHandler(API 예외 → ProblemDetail) · GlobalErrorController(/error)
│  └─ security/  AbsoluteSessionTimeoutFilter(로그인 후 12시간) · SessionIdCookieSerializer(세션 쿠키 형식 검사) · PasswordChangeRequiredFilter · SecurityErrorHandler(401/403)
│                LoginUser(인증 주체 — 세션에 직렬화 저장, 비밀번호 없음) · PasswordPolicy
└─ domain/
   ├─ auth/      로그인·세션·접속기록 (T11-01 — 서버 세션, PostgreSQL spring_session)
   │   api/AuthApiController   web/LoginPageController
   │   service/ LoginService(로그인 규칙 → LoginResult) · LoginSessionManager(세션 시작·고정 방지·동시 2개·현재 사용자 갱신·로그아웃·사용자 세션 종료)
   │            LoginRateLimiter(앱 메모리) · LoginHistoryRecorder(REQUIRES_NEW) · ClientInfo
   │            LoginHistoryQueryService(T08-02b 접속기록 조회 — 기본 30일·최대 3개월, 없는 아이디 마스킹, 반복 실패 = 잠금 기준 이상)
   │   mapper/LoginHistoryMapper(insert · search · count · repeatedFailures) · LoginHistorySearchCondition · LoginHistoryRow   domain/LoginEventType·LoginFailReason
   │   dto/LoginHistoryResponse · RepeatedLoginFailureResponse(masked())
   ├─ user/      계정·비밀번호·사용자 관리
   │   api/ UserMeApiController(/api/v1/users/me) · UserAdminApiController(/api/v1/users, ADMIN)
   │   web/ MyPasswordPageController(/my/password) · UserAdminPageController(/admin/users)
   │   service/ UserQueryService · UserCommandService · PasswordChangeService · TemporaryPasswordGenerator · InitialAdminBootstrap
   │   mapper/ UserMapper · PasswordHistoryMapper · UserInsertParam · UserSearchCondition
   │   domain/ AppUser · UserRole · UserStatus · UserSortColumn     dto/ 요청·응답 record
   ├─ product/   상품 메뉴 (M03) — 상품 + 옵션(SKU) 2단 구조, 재고 단위는 옵션 (docs/menus/M03-product.md 0장)
   │   api/ ProductCategoryApiController(/api/v1/product-categories) · ProductApiController(/api/v1/products) — 조회 로그인, 변경 ADMIN
   │        ProductExportApiController(POST /api/v1/product-exports — T09-04b 상품 CSV, 로그인 사용자·CSRF, 매입가 칸은 ADMIN 만)
   │   web/ ProductPageController(/products, /products/categories — 로그인 사용자, 관리 기능은 템플릿에서 ADMIN 만)
   │   service/ ProductCategoryQueryService · ProductCategoryCommandService · ProductQueryService · ProductCommandService(등록·채번·수정·삭제·옵션 — 옵션 생성 시 재고 행, 삭제 전 재고 확인은 InventoryCommandService) · ProductSkuCreated
   │            ProductExportService(T09-04b CSV: 옵션 1줄·2만 줄 → 감사 로그 recordSeparately → CsvWriter)
   │   mapper/ ProductCategoryMapper · ProductMapper(검색·exportRows 목록 조건 searchWhere·정렬 searchOrder 공유) · ProductSkuMapper · *InsertParam · ProductRow · ProductSkuRow · ProductSearchCondition · ProductExportRow
   │   domain/ ProductUnit · SkuStatus · ProductSortColumn     dto/ 요청·응답 record (ProductCategoryResponse 는 Mapper 가 바로 매핑, SkuResponse 매입가는 관리자만)
   ├─ customer/  거래처 메뉴 (M04) — 개인정보(대표자명·휴대폰) 마스킹, 원문 조회는 기록
   │   api/ CustomerApiController(/api/v1/customers — 조회·등록·수정 로그인 사용자, 비활성 PATCH·삭제 DELETE 는 ADMIN)
   │        CustomerExportApiController(POST /api/v1/customer-exports — T09-04b 거래처 CSV, 로그인 사용자·CSRF, 개인정보 마스킹 값만)
   │   web/ CustomerPageController(/customers — 로그인 사용자, 비활성·삭제 버튼은 관리자 표시 요소로 JS 가 판단)
   │   service/ CustomerQueryService(목록 마스킹·상세·원문 조회 기록) · CustomerCommandService(등록·코드 채번·수정·상태·논리 삭제, 번호 숫자만)
   │            CustomerExportService(T09-04b CSV: 목록 SQL search 재사용·마스킹·주소·메모 제외 → 감사 로그 → CsvWriter)
   │   mapper/ CustomerMapper · CustomerInsertParam · CustomerValues(정리된 입력, 수정용) · CustomerRow(원문, toString 마스킹) · CustomerSearchCondition
   │   domain/ CustomerStatus · CustomerSortColumn     dto/ CustomerInput(등록·수정 공통 항목) · CustomerCreateRequest · CustomerUpdateRequest · CustomerStatusRequest · CustomerSummaryResponse(목록) · CustomerResponse(상세) · CustomerExportRequest(CSV 조건 + 사유)
   ├─ inventory/ 재고 메뉴 (M06) — 옵션(SKU)별 현재고(inventory) + 재고 원장(inventory_transaction, 앱 수정·삭제 불가)
   │   web/ InventoryPageController(/inventories 현황, /inventories/transactions 이력)
   │   api/ InventoryApiController(/api/v1/inventories — 조회 로그인 사용자) · InventoryValuationApiController(/api/v1/inventory-valuations/current — 재고 금액, 관리자 @PreAuthorize) · InventoryTransactionApiController(/api/v1/inventory-transactions — 입고 로그인·조정 ADMIN, 권한을 입력 검증보다 먼저 / 이력 목록·한 건 조회 로그인)
   │   service/ InventoryQueryService(현황·상세·재고 금액 관리자) · InventoryHistoryQueryService(이력 목록·한 건, 한국 날짜 → 시각 범위) · InventoryCommandService(openStock 옵션 재고 행 생성, ensureNoStock 삭제 전 잠금 확인 — 상품 서비스가 호출, record 입고·조정)
   │   mapper/ InventoryMapper(조회·잠금·수량 변경) · InventoryTransactionMapper(이력 등록·조회) · InventoryTransactionInsertParam · InventoryTransactionSearchCondition · InventorySearchCondition · InventoryStock(잠근 행 수량)
   │   domain/ InventoryTxnType(증감 방향·직접 등록·조정) · InventoryRefType · InventoryReasonCode · InventorySortColumn     dto/ InventoryResponse(옵션 단위, Mapper 가 바로 매핑, 매입가 없음·판매가 있음 — 판매 등록 자동완성용) · InventoryTransactionRequest · InventoryTransactionResponse · InventoryHistoryResponse(이력 한 줄, signedQuantity) · InventoryValuationResponse(재고 금액)
   ├─ sales/     판매 메뉴 (M05) — 판매(sales_order) + 품목 스냅샷(sales_order_item), 판매번호 일자별 채번(doc_sequence)
   │   web/ SalesOrderPageController(/sales-orders 목록, /new 등록, /{id}/edit 수정, /{id} 상세 — 판매 ID 는 숫자만, data-order-id 로 JS 에 전달
   │        / /{id}/statement 거래명세서 T06-05 — 서버가 내용까지 그림, 확정 건만, StatementParty 공급자·공급받는자 칸)
   │   api/ SalesOrderApiController(/api/v1/sales-orders — 등록 T06-01, 목록·상세·수정·삭제 T06-02, 확정·취소 PATCH T06-03, 모두 로그인 사용자)
   │        SalesStatisticsApiController(/api/v1/sales-statistics — T07-01 매출 통계, 로그인 사용자)
   │        LastSalePriceApiController(/api/v1/customers/{id}/last-sale-prices — T09-07 지난번 판매 단가, 로그인 사용자 — 주소는 거래처 아래지만 판매 기록이라 판매 도메인)
   │        SalesOrderExportApiController(POST /api/v1/sales-order-exports — T09-04 판매 목록 CSV, 로그인 사용자·CSRF)
   │        RepurchaseReminderApiController(/api/v1/repurchase-reminders — T09-03 재구매 알림, 로그인 사용자 — 대시보드 카드지만 판매 기록 계산이라 판매 도메인)
   │   service/ SalesOrderCommandService(등록·수정 공통 prepare: 판매일 범위·거래처/옵션 상태·같은 옵션 줄 합산·금액 서버 계산 / 판매번호 / 수정·삭제는 행 잠금 후 DRAFT 확인
   │            / changeStatus 확정·취소: 판매 행 잠금 → 전이·재검사·취소 권한 → InventoryCommandService.saleOut·saleCancelIn)
   │            SalesOrderQueryService(목록 + 확정·임시 저장 합계, 상세, existsByCustomer — 거래처 삭제 전 확인용, lastPrices — T09-07 지난번 판매 단가·옵션 1~100개·거래처 확인)
   │            SalesStatisticsQueryService(T07-01 매출 집계 — 대시보드 요약 summary, 통계 statistics: 일별 0 채움·상품/거래처 상위 N, 확정 판매·판매일 기준 / T09-03 repurchaseReminders: 6개월·+7일·10곳 + 전체 수)
   │            SalesOrderExportService(T09-04 CSV: 사유·기간 필수·2만 줄 → 감사 로그 recordSeparately → CsvWriter)
   │            CompanyProperties(mirae.company.* — 거래명세서 공급자, 값은 application.yml 평문(공개 사업자 정보), 빈 값 null)
   │   mapper/ SalesOrderMapper(등록·검색·합계·상세·품목·잠금 lockById·머리 수정·품목 교체·임시 저장 삭제·확정·취소·findLastPrices 확정 판매 옵션별 최신 단가 DISTINCT ON·exportRows 목록 조건·정렬 공유 searchFrom/searchOrder) · DocSequenceMapper(일자별 번호 upsert)
   │           SalesOrderInsertParam · SalesOrderItemValues(정리된 품목 한 줄) · SalesOrderSearchCondition · SalesOrderTotals · SalesOrderDetailRow · SalesOrderLockRow · SalesOrderExportRow
   │           SalesStatisticsMapper(T07-01 요약·일별 generate_series·상품별·거래처별, T09-03 repurchaseCandidates 구매일·평균 간격·주 구매 LATERAL) · SalesSummaryRow(요약 집계 행) · RepurchaseReminderRow
   │   domain/ SalesOrderStatus · DocSequenceType · SalesOrderSortColumn · SalesStatisticsGroup(groupBy day|product|customer)
   │   dto/ SalesOrderInput(등록·수정 공통) · SalesOrderCreateRequest · SalesOrderUpdateRequest · SalesOrderStatusRequest · SalesOrderItemRequest · SalesOrderResponse(상세)
   │        SalesOrderItemResponse · SalesOrderSummaryResponse(목록 한 줄) · SalesOrderPageResponse(페이지 + 합계) · SalesStatisticsResponse(통계 한 줄) · LastSalePriceResponse(지난번 판매 단가) · SalesOrderExportRequest(CSV 조건 + 사유) · RepurchaseReminderResponse/Item(재구매 알림, 매장 전화 하이픈)
   │   (다른 도메인 정보는 그 서비스로: CustomerQueryService.findForSale → CustomerSaleInfo, findForStatement → CustomerStatementInfo(명세서용, 대표자명 원문·조회 기록), ProductQueryService.findSaleInfo → SkuSaleInfo.
   │    반대로 거래처 삭제는 SalesOrderQueryService.existsByCustomer 로 판매 이력 확인. 지난번 판매 단가의 거래처 확인도 findForSale)
   ├─ dashboard/ web/DashboardController(/dashboard 골격만 — 숫자·차트는 JS, 관리자 칸은 sec:authorize) · api/DashboardApiController(/api/v1/dashboard-summaries/current)
   ├─ receivable/ 외상·수금 메뉴 (M08, T09-01) — 수금(receipt, 논리 삭제) + 미수금은 저장하지 않고 계산(확정 판매 - 수금)
   │   api/ ReceivableApiController(/api/v1/receivables 현황 — 로그인) · ReceiptApiController(/api/v1/receipts 내역·한 건·등록 로그인, 삭제 ADMIN — URL 규칙 RECEIPT_MENU_APIS + @PreAuthorize)
   │   service/ ReceivableQueryService(기준일 기본 오늘, 잔액 ≠ 0 기본) · ReceiptQueryService(내역 + 합계, existsByCustomer — 거래처 삭제 전 확인) · ReceiptCommandService(등록: 수금일 1년 전~오늘·거래중지 거래처 허용 / 삭제: 논리 삭제, 감사 로그 RECEIPT)
   │   mapper/ ReceiptMapper(등록·검색·합계 sumAmount·한 건·논리 삭제·존재) · ReceivableMapper(WITH 판매·수금 합계 → 거래처별 잔액, search·count·totals) · ReceiptInsertParam · ReceiptSearchCondition · ReceivableSearchCondition · ReceivableTotals
   │   web/ ReceivablePageController(/receivables 현황 + 수금 등록 대화상자, /receipts 내역 — 로그인 사용자, 삭제 버튼은 관리자 표시 요소 receipt-admin-mode 로 JS 가 판단. 사이드바 메뉴 키 둘 다 receivables)
   │   domain/ ReceiptMethod(CASH·TRANSFER·CARD·ETC) · ReceiptSortColumn · ReceivableSortColumn     dto/ ReceiptCreateRequest · ReceiptResponse · ReceiptPageResponse(+amountTotal) · ReceivableResponse(음수 = 선수금) · ReceivablePageResponse(+asOf·합계 3개)
   │   (거래처 정보는 CustomerQueryService.findForSale 로, 판매·수금 테이블은 집계 SQL 이 읽기만 한다)
   └─ system/    시스템 관리 메뉴 (M09, 관리자 전용) — 컨트롤러만, 서비스는 각 로그의 주인 쪽(감사 로그 global/audit · 접속기록 auth)
       api/AuditLogApiController(/api/v1/audit-logs — URL 규칙 SYSTEM_MENU_APIS + @PreAuthorize) — T08-02
           LoginHistoryApiController(/api/v1/login-histories, /repeated-failures — 같은 방식) — T08-02b
       web/SystemPageController(/admin/audit-logs · /admin/login-histories)
   ├─ help/      사용 설명서 (M10, T10-01) — DB·API 없음, 설명서 원본은 templates/help/index.html
       web/HelpPageController(/help — 로그인 사용자, 화면만 돌려줌)
                 service/DashboardQueryService(자기 테이블 없음 — 판매 통계·재고 검색·사용자 검색 서비스로 숫자를 모음, 관리자만 계정 수) · dto/DashboardSummaryResponse

src/main/resources
├─ application.yml (공통·mirae.* 정책값) / application-local.yml / application-prod.yml
├─ db/migration/  V1__create_schema.sql · V2__create_app_user_and_login_history.sql · V3__create_product_and_category.sql · V4__create_customer.sql · V5__create_inventory.sql · V6__create_sales_order.sql · V7__create_audit_log.sql · V8__create_receipt.sql · V9__create_session_store.sql(로그인 세션 — T11-01)
├─ mapper/{auth,user,product,customer,inventory,sales,audit,receivable}/*.xml
├─ templates/ fragments/layout.html · fragments/export-dialog.html(CSV 사유 대화상자 — T09-04) · fragments/list.html(목록 쪽 넘기기 줄 pagination — T10-02) · auth/login · dashboard/index · user/password · user/admin-users · product/products·categories · customer/customers · inventory/inventories·transactions · system/audit-logs·login-histories · receivable/receivables(수금 등록 대화상자)·receipts · sales/orders·order-form(등록·수정 공용)·order-detail·statement(인쇄용, 사이드바 없음) · help/index(사용 설명서 — 절 id = 메뉴 키) · error/4xx·5xx
└─ static/ css/app.css(섹션 번호로 구분, 3절 레이아웃 — 좌측 메뉴는 상단 바 아래 화면 고정(860px 이하 해제), 21절 대시보드 막대 단계, 22절 감사 로그, 23절 접속 기록, 24절 미수금·수금, 27절 사용 설명서·화면 모형 .mock) · js/common/{api,notify,ui,list-page,autocomplete,download}.js(list-page = 목록 쪽 넘기기·조회·초기화 window.listPage — T10-02) · js/{auth,dashboard,user,product,customer,inventory,sales,system,receivable,help}/*.js · images/help/(설명서 흐름도 SVG)
           (dashboard/index.js — 요약·일별 30일·TOP5·재고 부족·서버 상태를 칸마다 따로 조회)

.run/MiraeApplication.run.xml   IntelliJ 공유 실행 구성 "MiraeApplication (local)" — 환경변수 없음 (RunConfigurationTest, T11-03)
```

**구현된 테이블**: `app_user`, `password_history`, `login_history`, `product_category`(기본 8개), `product`, `product_sku`, `customer`(+ 시퀀스 `customer_code_seq`), `inventory`, `inventory_transaction`(앱 계정 조회·등록만), `doc_sequence`, `sales_order`, `sales_order_item`, `audit_log`, `receipt`, `spring_session`·`spring_session_attributes`(로그인 세션, Spring Session 이 관리 — T11-01) (명세: `docs/tables/`). 나머지는 `docs/08-table-spec.md` 의 설계 기준.

---
