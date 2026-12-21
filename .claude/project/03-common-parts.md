# 03. 공통 부품 — 새로 만들지 말고 이것을 쓴다

> 주 독자: 이 저장소에서 코드를 작성하는 AI (사람 검토자도 같은 문서로 파악) · 기준: 지금 코드 (2026-12-17, T10-04 완료 시점)
> **언제 읽나**: 구현 전 (매 기능 개발) — 같은 기능을 다시 만들지 않기 위해
> **언제 고치나**: 새 공통 부품·패턴을 만들거나 사용법이 바뀔 때 — 코드와 같은 커밋에서. 목차: [README.md](README.md) · 갱신 규칙: [../harness/maintenance.md](../harness/maintenance.md)

## 1. 오류 응답
- 업무 오류: `throw new BusinessException(ErrorCode.XXX)` → `GlobalExceptionHandler` 가 ProblemDetail(`type·title·status·detail·instance·code·timestamp·errors`)로 변환
- **목록(줄) 입력의 어느 줄이 문제인지**: 404·409 업무 오류도 `errors[]` 에 `items[n].skuId` 처럼 줄 위치를 담아 한 번에 모두 알린다 (본보기: `SalesOrderCommandService.orderableSkus`)
- 필드별 사유가 여러 개: `new BusinessException(ErrorCode.INVALID_INPUT, null, List.of(new FieldErrorDetail("field", "사유")))` — 사유에 **입력값(비밀번호 등)을 넣지 않는다**
- 새 코드는 `global/error/ErrorCode` 에 상태별 구역에 추가 (`USER_NOT_FOUND`, `LOGIN_ID_DUPLICATED` 처럼 도메인 접두어). 문구는 사용자에게 보이는 한글
- `@Valid` 실패·잘못된 파라미터 타입·제약 위반은 자동으로 400 `INVALID_INPUT` + `errors[]`
- DB 유일 제약 위반(`DuplicateKeyException`)은 공통 409 — 의미 있는 코드가 필요하면 서비스에서 사전 확인 + 잡아서 도메인 코드로 (본보기: `UserCommandService.create`)
  - 유일 제약이 여러 개면 잡은 뒤 다시 조회하지 말고(트랜잭션이 이미 실패 상태 → S-011) 원인 메시지의 **제약 이름**으로 구분 (본보기: `ProductCategoryCommandService.create`)
  - 삭제를 막는 외래키 위반(`DataIntegrityViolationException`)도 사전 확인 + 잡아서 도메인 코드로 (본보기: `ProductCategoryCommandService.delete` → `CATEGORY_IN_USE`)
- **401 은 "로그인 필요"에만** 쓴다. 화면 공통 JS 가 401 을 받으면 로그인 화면으로 보낸다 (예: 현재 비밀번호 틀림은 400) → S-020

## 2. 목록 API (페이지·정렬)
- 컨트롤러: `page`(기본 0, `@Min(0)`), `size`(기본 `PageRequest.DEFAULT_SIZE`, `@Min(1) @Max(PageRequest.MAX_SIZE)`), `sort`(문자열) → `new PageRequest(page, size)`
- 정렬: 도메인별 허용 목록 enum(`implements SortColumn`) + `Sort.parse(sort, XxxSortColumn.class, DEFAULT_SORT)` → 허용 외 400
- Mapper XML: 정렬 컬럼은 `<choose><when test="sort.column().name() == 'LOGIN_ID'">login_id</when>…` — **`${}` 절대 금지**. 같은 값 정렬 고정용 `, pk ASC` 추가, NULL 위치 명시
- 응답: `PageResponse.of(content, pageRequest, total)` — 0건이면 목록 조회 생략
- 검색어 LIKE: 서비스에서 `LikePattern.escape(keyword)`(`global/common`, `\ % _` 이스케이프·공백뿐이면 null) + XML `ILIKE '%' || #{kw} || '%' ESCAPE '\'` (본보기: `ProductQueryService.search`)
- **선택 입력 칸 정리**(메모·브랜드·지역 검색 등 — 비면 null, 앞뒤 공백 제거): `Texts.blankToNull(value)`(`global/util`, `import static`) — 앞뒤 공백은 `strip()`(전각 공백 포함, 2026-12-17 사용자 결정). 서비스에 `blankToNull` 사본·`isBlank() ? null` 을 다시 만들지 않는다 (가드 `ServerCommonPartsGuardTest`, T10-04)
- 본보기: `UserAdminApiController.list` → `UserQueryService.search` → `UserMapper.xml#searchWhere·search·count`
- **부모 + 자식 목록**(상품 + 옵션): 부모 한 페이지를 읽고 자식은 `IN (<foreach> #{id})` 한 번으로 읽어 서비스에서 묶는다 (N+1 금지). 본보기: `ProductQueryService.withSkus`, `ProductSkuMapper.xml#findByProductIds`
- **목록 + 조건 전체 합계**(판매 목록의 확정·임시 저장 합계): 공통 `PageResponse` 를 바꾸지 말고, 같은 5개 필드에 합계 필드를 더한 메뉴 전용 응답 record 를 만든다 — 합계는 같은 검색 조건 `<sql>` 을 재사용한 `sum(…) FILTER (WHERE …)` 한 문장 (본보기: `SalesOrderPageResponse.of`, `SalesOrderMapper.xml#totals`)
- **예외 — 코드성 작은 목록**(수십 건 이하, 선택 목록용)은 페이지 없이 배열로 (사용자 결정 필요, API 명세에 사유 기록). 본보기: `ProductCategoryApiController.list` (2026-12-03)

## 3. 로그인 사용자 · 시간 · 권한
- 컨트롤러에서 로그인 사용자: `@AuthenticationPrincipal LoginUser actor` → `actor.userId()`, `role()`, `sessionId()`
- 현재 시각은 **`Clock` 빈 주입** (`OffsetDateTime.now(clock)`) — 테스트에서 고정 시계 사용. `now()` 직접 호출 금지
- **조회 기간 검사는 `SearchPeriod`**(`global/common`, T10-04 — 오류 문구·필드는 여기에만, 가드 `ServerCommonPartsGuardTest`):
  - 기간을 비워 둘 수 있는 목록(판매·수금·재고 이력): `SearchPeriod.check(from, to, MAX_PERIOD)` — 비면 통과, 시작일 > 종료일 400(`from`), 최대 기간 초과 400(`to` "조회 기간은 최대 1년입니다."). 최대 기간은 서비스 상수 `static final Period MAX_PERIOD = Period.ofYears(1)` (본보기: `SalesOrderQueryService.search` — 매출 통계·판매 CSV 는 `SalesOrderQueryService.MAX_PERIOD` 를 같이 씀)
  - 기간이 꼭 있어야 하는 조회(감사 로그·접속기록·매출 통계): `SearchPeriod.resolve(from, to, MAX_PERIOD, 기본 기간)` — 둘 다 비면 기본 기간(`SearchPeriod.recentDays(n, clock)` 오늘 포함 최근 n일 / `SearchPeriod.thisMonth(clock)` 이번 달 1일~오늘), 하나만 있으면 400(빈 쪽 "시작일과 종료일을 함께 입력해 주세요."), 그 외는 `check` 와 같음 (본보기: `AuditLogQueryService.search`, `SalesStatisticsQueryService.statistics`)
  - 시각 범위가 필요하면 `period.startInclusive()`(시작일 00:00 한국)·`period.endExclusive()`(종료일 다음 날 00:00, 미포함)
  - 판매일·수금일 **입력** 범위(1년 전~30일 후 등)는 조회 기간이 아니라 업무 규칙이라 각 서비스에 둔다
- **DATE 칼럼 기간 조회**(판매일 등 업무 날짜): 시간대 변환 없이 `>= from`·`<= to` 로 그대로 비교 — 기간 검사는 위 `SearchPeriod.check` (본보기: `SalesOrderQueryService.search`). 아래 시각(TIMESTAMPTZ) 기간과 구별
- **날짜 기간 조회**(이력·매출 등): 요청은 `yyyy-MM-dd` 날짜(`@DateTimeFormat(iso = DATE) LocalDate`), 서비스가 한국 시간(Asia/Seoul) 기준 [시작일 00:00, 종료일 다음 날 00:00) 시각 범위로 바꿔 `>=`·`<` 로 조회 — DB 는 UTC. 시작일 ≤ 종료일·최대 기간은 위 `SearchPeriod` 로 400 (본보기: `InventoryHistoryQueryService.search`). 한국 날짜·시간대는 공통 `BusinessTime`(`global/common`) — `BusinessTime.today(clock)`(오늘 한국 날짜, 판매일 범위 검사), `BusinessTime.startOf(date)`(그날 00:00) (T06-01 에 공통으로 옮김)
- 권한: URL 규칙은 `SecurityConfig.authorizeHttpRequests` (관리자 `/admin/**`, `/api/v1/users/**`, 상품 메뉴 변경 요청 `PRODUCT_MENU_APIS`, 거래처 비활성·삭제 `CUSTOMER_MENU_APIS`, 시스템 관리(감사 로그·접속기록) 전부 `SYSTEM_MENU_APIS`, 수금 삭제 `RECEIPT_MENU_APIS`). 기능별 세부 권한은 컨트롤러 `@PreAuthorize("hasRole('ADMIN')")` (이중 방어)
  - 조회는 모두, 변경만 ADMIN 인 메뉴는 **URL 규칙(HttpMethod 별)도 꼭** 둔다 — `@PreAuthorize` 만 있으면 권한 없는 사용자가 403 대신 입력 검증 400 을 받는다 (S-042, 보안 설정 변경이라 승인 필요)
  - **같은 URL 에서 본문 값에 따라 권한이 갈리면**(입고는 모두·조정은 ADMIN): URL 규칙으로 나눌 수 없다. 본문에 `@Valid` 를 붙이지 말고 ① 권한(본문 값 확인) → ② Bean Validation 검증기(jakarta Validator 주입)로 직접 검증(400 `INVALID_INPUT` + `errors[]`) → ③ 서비스 순으로, 서비스도 권한을 한 번 더 검사 (본보기: `InventoryTransactionApiController.create`, `InventoryCommandService.record` — 2026-12-03 사용자 결정, SecurityConfig 변경 없음)
  - **관리자 전용 조회**(본문·입력값 없는 GET, 예: 매입가 기준 재고 금액): `@PreAuthorize("hasRole('ADMIN')")` + 서비스 재검사로 충분 — 입력 검증이 없어 S-042 문제가 없다 (본보기: `InventoryValuationApiController.current`, `InventoryQueryService.valuation` — 2026-12-03 사용자 결정 A안)
- 등록자·수정자: 테이블의 `created_by`/`updated_by` 에 `actor.userId()`
- **개인정보 마스킹** (ISMS P-2·L-4): `global/util/Masking` — `name`(김*희)·`phone`(010-****-5678, 숫자만 저장된 값)·`formatPhone`·`formatBusinessNo`·`loginId`(로그인 시도에 입력된 아이디 — 앞 2글자 + `****`, 길이 숨김, T08-02b: 없는 아이디 시도는 비밀번호일 수 있음). 목록 응답은 항상 마스킹, 원문은 상세의 `unmask=true` 로만 주고 **누가 언제 어느 대상을 봤는지 기록**(감사 로그 `VIEW_PERSONAL_INFO` 를 `recordSeparately` 로 — 원문을 돌려주기 **전에**, 번호는 남기지 않음, 아래 감사 로그 항목). 원문을 담는 record(조회 행·요청·상세 응답)는 `toString` 을 마스킹으로 재정의 (본보기: `CustomerRow`, `CustomerCreateRequest`, `CustomerQueryService.detail`)
- **역할별로 숨길 필드**(예: 매입가는 관리자만): 서비스가 `show…` 플래그로 값을 null 로 만들고 응답 record 필드에 `@JsonInclude(JsonInclude.Include.NON_NULL)` — 필드 자체가 빠진다 (본보기: `SkuResponse.of`, 컨트롤러 `ProductApiController.isAdmin`, 대시보드 관리자 칸 `DashboardSummaryResponse`). 테스트는 `jsonPath(…).doesNotExist()` 가 null 값도 통과시키므로 본문에 필드 이름이 없는지로 확인 → S-044

## 4. 세션·인증 (건드리기 전 `01-invariants.md` 확인)
- 사용자 로그인 강제 종료: `LoginSessionManager.endAllForUser(userId, keepSessionIdOrNull)` — 역할·상태 변경, 비밀번호 초기화(대상 전부), 본인 비밀번호 변경(현재 세션 `LoginSessionManager.currentSessionId(request)` 빼고). 세션 삭제는 Spring Session 이 **별도 트랜잭션**으로 바로 커밋한다(업무가 롤백돼도 되살아나지 않음)
- 세션에 담긴 로그인 사용자(`LoginUser` — 역할·이름·비밀번호 변경 필요)가 바뀌면 → 대상 세션 종료(다시 로그인)하거나, 본인 요청이면 `LoginSessionManager.updateCurrentUser` 로 현재 세션 갱신 (본보기: `UserMeApiController.changePassword`)
- 세션은 로그인 성공 때만 `LoginSessionManager.start` 가 만든다 — 다른 코드에서 `request.getSession()`(만들기)을 부르지 않는다 (`getSession(false)` 만)
- 접속기록: `LoginHistoryRecorder` (별도 트랜잭션, 실패해도 업무 계속)

## 4.1 감사 로그 (T08-01·T08-01b — 규칙 `docs/menus/M09-system.md` 1.1)
- **적용 범위**: 사용자·비밀번호·개인정보 원문 조회·판매(1부), 카테고리·상품·옵션·거래처 변경과 재고 입고·조정(2부), 수금 등록·삭제(T09-01 — 새 대상 종류 `RECEIPT`, V8). 새 변경 기능(마스터 데이터·금액·재고·권한)을 만들면 **같은 task 에서 기록을 붙인다** — 대상 식별은 `identify…(코드, 이름)` 도우미, 수정은 기존 행을 먼저 읽어 전·후 비교 (본보기: `ProductCommandService.updateSku`, `CustomerCommandService.update`, `InventoryCommandService` 입고·조정)
- 중요 변경·개인정보 원문 조회는 `global/audit/AuditLogger` 로 남긴다. 상세는 **`AuditChanges` 로만** 만든다: `target`(코드·이름 — 지워져도 알아보게) · `change`(바뀐 항목만, 금액 `compareTo`) · `changeMasked`(개인정보, `Masking::phone` 등) · `changeHidden`(메모 등 자유 입력 — "바뀌었음" 만) · `value`(사유·품목 수 등). 이름에 password·hash·token·secret 이 들어가면 예외
- **변경**: 서비스 트랜잭션 안에서 `auditLogger.record(actorId, 행위, 대상 종류, 대상 ID, 상세)` — 같은 트랜잭션(MANDATORY)이라 업무와 함께 커밋·롤백. 세션 종료(별도 트랜잭션이라 되돌릴 수 없음)처럼 **되돌릴 수 없는 작업보다 먼저** 부른다 (본보기: `UserCommandService.recordUpdate`, `PasswordChangeService.changePassword`)
- **수정**: 변경 전 값을 먼저 읽어 두고 바뀐 항목이 없으면(`hasChanges()` false) 기록하지 않는다. 한 요청은 한 줄 (본보기: `SalesOrderCommandService.update` — 상세 조회로 전·후 비교)
- **원문 조회**(읽기 전용 트랜잭션): `auditLogger.recordSeparately(…)` — 별도 트랜잭션. 원문을 돌려주기 **전에** 부르고 예외를 잡지 않는다 → 기록이 실패하면 원문이 나가지 않는다 (본보기: `CustomerQueryService.detail`)
- 새 행위·대상 종류: `AuditAction`·`AuditTargetType` + V7 CHECK + **감사 로그 화면 선택지·한글 표(`audit-logs.html`, `audit-logs.js`)** 를 함께 바꾼다 (스키마 변경 — 승인 필요, `AuditSchemaTest` 가 enum ↔ CHECK, `SystemPageControllerTest#optionsMatchEnums` 가 enum ↔ 선택지 확인)
- 상세에 새 항목 이름을 쓰면 화면 `audit-logs.js` 의 `FIELD_LABEL`(·코드 값이면 `VALUE_LABEL`)에 한글을 더한다 — 없어도 이름 그대로 보이지만 읽기 어렵다
- 조회(T08-02): `AuditLogQueryService.search` — 관리자 전용, 기간 기본 최근 7일·최대 3개월, 상세는 JSON 객체로 응답. 다른 화면에서 "이 대상의 변경 이력" 이 필요하면 API 의 `targetType`·`targetId` 조건을 쓴다
- 접속기록 조회(T08-02b): `LoginHistoryQueryService` — 관리자 전용, 기본 최근 30일·최대 3개월, 없는 아이디 시도의 아이디는 `Masking.loginId`, 반복 실패 기준은 잠금 기준 `mirae.auth.max-failed-attempts`(`AuthProperties`, 따로 두지 않음). 새 이벤트(`LoginEventType`)를 추가하면 화면 선택지·`EVENT_LABEL`(`login-histories.html`·`.js`)도 함께 (`SystemPageControllerTest#loginEventOptionsMatchEnum`)
- 기존 애플리케이션 로그(`log.info`)는 지우지 않는다 (감사 로그와 별개)

## 4.2 CSV 다운로드 (T09-04 — 규칙 `docs/menus/M09-system.md` 1.4)
- 새 목록에 CSV 가 필요하면 **이 부품을 쓰고 다시 만들지 않는다** (본보기: `SalesOrderExportService`·`SalesOrderExportApiController`, 화면 `orders.html`·`orders.js` `openExport` / 역할별 칸: `ProductExportService`(매입가는 관리자만 — 컨트롤러가 역할을 넘김) / 개인정보: `CustomerExportService`(목록 SQL `search` 를 한도 + 1 로 재사용, `Masking` 값만))
- 서버: 요청 record 에 목록 조건 + `@NotNull @Valid ExportReasonRequest reason` → 서비스에서 `reason.check()`(기타 사유) → 목록과 **같은 SQL 조각**으로 한도 + 1 줄 조회(넘으면 400) → `auditLogger.recordSeparately(actorId, DOWNLOAD, 대상 종류, null, reason.auditDetail(조건 맵, 줄 수))` (**파일을 만들기 전에**, 예외를 잡지 않음 → 기록 실패 시 파일 없음) → `CsvWriter.withHeader(…).row(Arrays.asList(…))` → `new CsvFile(파일 이름, csv.toBytes(), csv.rowCount())` → 컨트롤러 `toResponse()` (text/csv·한글 파일 이름·no-store·`X-Row-Count`)
- CSV 칸: 표시 형식(상태 한글, 날짜·일시 한국 시각, 사업자번호·전화 하이픈)은 서비스가 글자로 바꿔 넣고, 금액·수량은 숫자 그대로(엑셀 합계). 개인정보는 `Masking` 한 값만, 자유 입력 메모는 넣지 않는다. 수식 주입 방지·BOM·따옴표는 `CsvWriter` 가 한다
- 요청은 **POST** (기록이 남는 요청·CSRF 보호). URL 은 `/api/v1/{목록}-exports`
- 화면: 템플릿에 `<th:block th:replace="~{fragments/export-dialog :: dialog}">` + `scripts` 조각 뒤·화면 스크립트 앞에 `static/js/common/download.js`, 버튼에서 `window.exporter.open({ title, description, url, body: () => 지금 조회된 조건 })`. 파일 받기만 필요하면 `window.api.download(url, body)` → `{fileName, size, rowCount}`
- 감사 로그 상세에 새 조건 이름을 쓰면 `audit-logs.js` `FIELD_LABEL` 에 한글을 더한다

## 4.3 사용 설명서 절 (T10-01 — 규칙 `docs/menus/M10-help.md` 3장)
- 화면을 새로 만들거나 바꾸면 `templates/help/index.html` 의 그 메뉴 절(id = 좌측 메뉴 키)을 같은 커밋에서 고친다. 좌측 메뉴 아래 "이 화면 사용법" 이 `/help#{키}` 로 온다
- 절 태그에 찾기용 핵심어 `data-keywords="버튼 이름, 업무 용어, …"` (찾기는 제목·핵심어가 맞는 절만 보인다 — `HelpCoverageTest` 가 빈 핵심어를 잡음)
- 절 모양: 제목 + "화면 열기 →" / 한 줄 설명(`help-lead`) / 화면 그림(`.mock` 모형 — `mock-top`·`mock-search`·`mock-table`>`mock-row`·`mock-btn`·`mock-tag`, 동그라미 번호 `mock-no`) / 번호 설명 표(`help-table`) / 단계(`help-steps`) / 팁(`help-tip`)·주의(`help-warn`) — 본보기 `sales` 절
- 관리자만 쓰는 기능은 문장 또는 절을 `sec:authorize="hasRole('ADMIN')"` 안에, 권한이 바뀌면 `roles` 절 권한 표, 새 오류 문구는 `faq` 절
- 흐름도는 `static/images/help/*.svg` — `style` 대신 표현 속성(fill·stroke), 글자는 한글 글꼴 목록. 설명서에 넣지 않은 SVG 는 두지 않는다

## 5. MyBatis
- SQL 은 `src/main/resources/mapper/{도메인}/*.xml`, 바인딩 `#{}` 만
- record DTO 로 바로 조회 가능 (생성자 인자명 = 컬럼 camelCase). 목록은 필요한 칼럼만 담은 응답 record 로 (해시 등 민감 칼럼은 읽지도 않기)
- `<if test>` 안에서 record 값은 **메서드 호출 형태** `cond.role() != null` → S-012
- 생성 키가 필요한 INSERT 는 setter 있는 Param 클래스 (`UserInsertParam`, `useGeneratedKeys`)
- 동시성이 걸린 불변 조건(예: "관리자 최소 1명")은 `SELECT … ORDER BY pk FOR UPDATE` 로 잠근 뒤 판단 (본보기: `UserMapper#lockActiveAdmins`)
- **상태가 있는 문서의 수정·삭제**(판매 DRAFT 만): 행을 `SELECT status … FOR UPDATE`(`flushCache="true" useCache="false"`)로 잠그고 상태 확인 → 아니면 409, 없으면 404를 입력 검사보다 먼저. 변경 SQL 에도 `AND status = 'DRAFT'` 를 두어 이중 방어 (본보기: `SalesOrderMapper#lockById`, `SalesOrderCommandService.requireDraft`). 자식 목록 수정은 전체 교체(모두 삭제 → 다시 등록)
- **부모-자식 변경의 동시성**(옵션 최소 1개·이름 중복 금지 등): 자식을 바꾸기 전에 부모 행을 `SELECT … FOR UPDATE` 로 잠그고 자식 목록을 읽어 판단 (본보기: `ProductMapper#lockForUpdate`, `ProductCommandService.deleteSku`)
- **코드 자동 채번**: 부모 행의 번호 칼럼을 `UPDATE … SET n = n + 1 … RETURNING n` 한 문장으로 올린다 (동시 요청에도 안 겹침). `<select flushCache="true" useCache="false">` 필수 → S-043. 이미 쓰인 코드면 다음 번호로 건너뛴다 (본보기: `ProductCategoryMapper#nextProductSeq`, `ProductCommandService.nextProductCode`)
- **부모 행이 없는 코드 채번**(거래처 `C-0001`): DB 시퀀스 `SELECT nextval('…')` — 같은 이유로 `flushCache="true" useCache="false"` 필수(S-043). 롤백된 번호는 비고 재사용하지 않는다 (본보기: `CustomerMapper#nextCodeSeq`, `CustomerCommandService.nextCode`)
- **숫자만 저장하는 번호**(전화·사업자번호): 요청 DTO 정규식은 하이픈 선택·빈 문자열 허용(`^$|…`), 서비스가 숫자만 남겨(빈 값 null) 저장, DB CHECK 가 숫자 형식 강제, 응답에서 `Masking.format…` 로 하이픈 표시 (본보기: `CustomerCreateRequest`)
- **등록·수정 요청의 항목이 같으면**: 두 record 가 같은 인터페이스(접근자)를 구현하게 해 서비스의 정리 로직을 하나로 (본보기: `CustomerInput`, `CustomerCommandService.normalize`). 수정 시 유일값 중복 확인은 자기 자신 제외(`excludeCustomerId`)
- **여러 행을 잠그고 판단**(재고 등): `SELECT … WHERE id IN (<foreach>) ORDER BY id FOR UPDATE OF 별칭` — ID 오름차순으로 잠가 교착 방지, 조인한 다른 테이블은 잠그지 않게 `OF`. 결과를 받아 판단 (본보기: `InventoryMapper#lockBySkuIds`, `InventoryCommandService.ensureNoStock`)
- **일자별 문서번호**(판매번호 `SO-yyyyMMdd-0001`): `doc_sequence` 에 `INSERT … ON CONFLICT DO UPDATE SET last_value = last_value + 1 RETURNING last_value` 한 문장 — 동시 요청에도 안 겹침, `flushCache="true" useCache="false"` 필수(S-043). 새 문서 종류는 `DocSequenceType` + CHECK 확장 (본보기: `DocSequenceMapper#next`, `SalesOrderCommandService.create`)
- **다른 도메인 정보 읽기**(판매 → 거래처·옵션, 거래처 삭제 → 판매 이력): 그 도메인 서비스에 용도별 조회 메서드를 두고(개인정보 없이 필요한 값만 record 로) 호출한다 (본보기: `CustomerQueryService.findForSale`, `ProductQueryService.findSaleInfo` — 여러 ID 는 한 번에 읽어 Map, `SalesOrderQueryService.existsByCustomer`). 서로 호출할 때는 조회 서비스끼리만 의존하게 해 순환을 피한다
- **여러 도메인을 모으는 요약**(대시보드): 자기 테이블·Mapper 없이 각 도메인 **서비스**를 부른다. 건수는 기존 목록 검색을 한 행짜리 페이지(`new PageRequest(0, 1)`)로 불러 `totalElements` 를 쓴다 — 목록 화면의 필터와 같은 기준이라 카드를 눌러 가도 숫자가 같다. 집계 SQL 은 데이터가 있는 도메인에 둔다 (본보기: `DashboardQueryService.summary`, `SalesStatisticsQueryService`)
- **집계 SQL**: 기간 안 여러 합계는 한 번 읽고 `sum(…) FILTER (WHERE …)` + `COALESCE(…, 0)` (없어도 0, null 아님). 빈 날을 0 으로 채우는 일별은 `generate_series` 에 `LEFT JOIN`. 묶음 기준(`groupBy`)은 enum 별로 SQL 을 따로 두어 입력이 SQL 에 들어가지 않게, 상위 N 은 `LIMIT #{limit}` + 같은 값이면 코드 순 (본보기: `SalesStatisticsMapper.xml`, `SalesStatisticsGroup.parse`). 기간은 `SearchPeriod.resolve(…, SalesOrderQueryService.MAX_PERIOD, SearchPeriod.thisMonth(clock))` (기본 이번 달, 최대 1년)
- **금액은 서버가 계산**: 요청 record 에 금액·합계 필드를 두지 않는다(보내도 Jackson 이 무시). 서버가 계산해 저장하고 DB CHECK(금액=수량×단가, 공급가액+세액=합계)가 한 번 더 막는다. 공급가액은 `×10/11` 반올림 (본보기: `SalesOrderCommandService.supplyAmount`)
- **다른 도메인의 부속 행**(옵션 → 재고 행): 그 도메인의 서비스 메서드를 호출해 같은 트랜잭션에서 만든다 — 다른 도메인 Mapper 를 직접 쓰지 않는다 (본보기: `ProductCommandService.create` → `InventoryCommandService.openStock`)
- **재고 수량은 `inventory` 한 곳**, 증감은 반드시 이력(`inventory_transaction`) 1건과 같은 트랜잭션 — 이력은 앱이 고치거나 지울 수 없다(정정은 반대 방향 조정). 증감 방향은 `InventoryTxnType.increases()`
  - **재고 증감 순서** (본보기: `InventoryCommandService.record`): 재고 행 잠금(`InventoryMapper#lockQuantity`, 재고 행만 `FOR UPDATE`) → **다음 문장으로** 옵션·상품 삭제 여부(`InventoryMapper#isActiveSku`) → 새 수량 계산(음수면 409 `INSUFFICIENT_STOCK`) → 수량 변경 + 이력 등록. 삭제 여부를 잠금 문장의 조인으로 보면 잠금을 기다리는 사이 커밋된 삭제를 못 볼 수 있다(READ COMMITTED 는 문장마다 새로 읽음). 판매 확정·취소(T06)도 이 순서를 따른다
  - **여러 옵션을 한 번에 증감**(판매 확정·취소, 본보기: `InventoryCommandService.saleOut`·`saleCancelIn`): 재고 행을 옵션 ID 오름차순으로 한 번에 잠금(`lockBySkuIds`) → 부족한 줄을 **모두** 모아 409 (아직 아무것도 안 바꿈) → 옵션 ID 순으로 수량 변경 + 이력. 오류 위치는 호출한 쪽이 `StockChangeLine` 의 `errorField`·`label` 로 넘긴다(재고 도메인은 판매 줄 번호를 모름). 삭제된 옵션은 재고 0 이라 부족으로 걸린다
  - **문서 상태 전이 + 재고**(판매 확정·취소, 본보기: `SalesOrderCommandService.changeStatus`): 잠금 순서는 언제나 **문서 행 → 재고 행** (수정·삭제도 문서 행을 먼저 잠가 교착 없음). 요청 조합 오류(400)는 잠그기 전, 권한(본문·소유자에 따른 403)은 상태보다 먼저
- 마스터 데이터는 물리 삭제 대신 상태값/`is_deleted`

## 6. 화면 (Thymeleaf + JS)
- 골격: `templates/{도메인}/*.html` — `fragments/layout :: head('제목')`, `topbar`, `sidebar('메뉴키')`, `scripts` 조립 (본보기: 관리자 전용 `templates/user/admin-users.html`, 조회는 모두·변경은 관리자 `templates/product/products.html`)
- **역할별 화면**(조회는 모두·변경은 관리자): 등록 버튼·관리 칸·대화상자를 `sec:authorize="hasRole('ADMIN')"` 로 감싸 일반 사용자 HTML 에 아예 내려보내지 않고, JS 는 대화상자 존재로 관리자 여부를 판단(`const isAdmin = !!$('…-dialog')`)해 이벤트 연결을 건너뛴다. 화면 숨김은 편의 — 실제 통제는 API 권한 (본보기: `products.html`, `products.js`)
  - 대화상자가 모두에게 필요한 화면(등록·수정은 모두, 일부 동작만 관리자)은 관리자에게만 그리는 표시 요소 `<span id="…-admin-mode" hidden sec:authorize="hasRole('ADMIN')">` 로 판단 (본보기: `customers.html`, `customers.js`)
- **개인정보 원문을 다루는 화면**: 목록·상세는 API 의 마스킹 값을 그대로 보여 주고, 원문은 [보기] 버튼·수정 대화상자를 열 때만 `?unmask=true` 로 요청(서버 기록). 대화상자 `close` 이벤트에서 화면에 남은 원문을 지운다 (본보기: `customers.js` `clearDetail`·`clearForm`)
- 사이드바 메뉴 활성화: `layout.html` 의 "준비 중" `<span>` 을 `<a class="nav-link" th:classappend="${active == '키'} ? 'is-active'" …>` 로 교체
- 데이터: `static/js/{도메인}/*.js` 에서 `window.api.get/post/put/patch/delete(url, body, { query, silent })`, 파일 받기는 `window.api.download(url, body)` (T09-04 — 4.2)
  - CSRF 헤더 자동, 401 → 로그인 화면, 403 `PASSWORD_CHANGE_REQUIRED` → 비밀번호 변경 화면, 그 외 오류는 공통 알림 (`silent: true` 면 화면에서 직접 표시)
  - 오류 객체: `e.status`, `e.code`, `e.detail`, `e.errors[{field, reason}]`
- 알림: `window.notify.success|info|error(message, title?)`
- **화면 도우미 `window.ui`** (`static/js/common/ui.js`, `scripts` 조각이 자동 로드 — T03-04): `el(tag, class, text)`, `button(text, class, onClick)`, `showError(box, apiError)`/`clearError(box)`(대화상자 오류 상자), `formatNumber(n)`("9,000"), `intValue(input)`(정수·null·NaN), `emptyRow(message, colSpan)`, `bindDialogClose()`, **날짜(T10-03)** `toDateValue(date)`("2026-12-17" — 날짜 칸 값), `today()`, `recentDays(n)`·`thisMonth()`(기본 기간 `{ from, to }` — 화면의 `setDefaultPeriod` 는 이것을 검색 칸에 넣는 한 줄), `formatDateTime(value, { seconds })`("2026-12-17 14:30", 기록 화면인 감사 로그·접속기록만 `seconds: true` — 2026-12-17 사용자 결정, 빈 값 "-"·읽을 수 없는 값은 그대로), `formatDate(value)`(날짜만). 모두 브라우저 시간 기준 — 서버 기준일이 있으면 그것을 쓴다(대시보드 `baseDate`). 화면 JS 에 날짜 함수·`padStart` 날짜 조립을 다시 만들지 않는다(가드 `DateHelperGuardTest`). 새 화면은 이것을 쓰고 다시 만들지 않는다 (`admin-users.js` 는 이전에 만들어져 자체 사본 보유)
- **목록 화면 쪽 넘기기·조회·초기화 `window.listPage.attach({ form, state, unit, readForm, resetForm, load, search })`** (`static/js/common/list-page.js`, `scripts` 조각이 자동 로드 — T10-02): 표 아래에 `<div th:replace="~{fragments/list :: pagination}"></div>`(id 고정 `page-prev`·`page-info`·`page-next` — 한 화면에 목록 하나), 표에 `aria-describedby="page-info"`. 화면 JS 는 `const list = window.listPage.attach({...})` 로 연결하고 `load` 안에서 요청을 `list.fetch(() => window.api.get(url, { query: { ..., page: state.page, size: state.size } }))` 로 감싼다 → 쪽 안내 "1 / 3 페이지 · 총 N{unit}"·[이전]/[다음] 비활성·**마지막 쪽이 비면 앞 쪽으로 다시 요청**까지 공통. [조회] = `readForm()`(false 면 중단 — 기간 오류 등) → 첫 쪽 → `search`(없으면 `load`), [초기화] = `form.reset()` → `resetForm()`(기본 기간·주소 조건 지우기 등) → 같은 순서, [이전]/[다음] = 쪽만 옮겨 `load`. `readForm` 은 검색 칸 → `state` 만 하고 `state.page` 는 건드리지 않는다. 다른 버튼에서 "검색 칸 읽기 → 첫 쪽 → 조회" 는 `list.search()`. 화면에 `renderPagination`·쪽 넘기기 버튼 연결을 다시 만들지 않는다 (본보기: 단순 `customers.js`, 기본 기간 `transactions.js`, 주소 조건·초기화 추가 동작 `orders.js`, 조회 때만 다른 카드도 `login-histories.js` `search: loadAll`, 가드 `ListPageGuardTest`)
- **자동완성 `window.autocomplete.attach({ input, list, search, render, onSelect })`** (`static/js/common/autocomplete.js` — T06-04, 필요한 화면만 `scripts` 조각 뒤·화면 스크립트 앞에 직접 싣는다): 입력 칸(`role="combobox"`) + 바로 아래 `<ul class="ac-list" role="listbox" hidden>` 을 `.ac-field` 로 감싼다. `search(term)` 은 배열을 돌려주는 async 함수(`silent: true` 로 호출 — 실패는 목록 안에 표시), `render(item)` 은 `{ label, meta, note, disabled }`. ↓/↑·Enter·Esc, 250ms 지연, 늦게 온 결과 버림, `clear()` 로 비우기. 새 검색 칸은 이것을 쓰고 다시 만들지 않는다 (본보기: `order-form.js` 거래처·상품 검색, `receivables.js` 거래처 검색 — 거래중지 포함이라 상태 조건 없음)
- **화면 간 결과 전달**(저장 후 다른 화면으로 이동해 안내): `sessionStorage` 에 대상 ID·문구·오류만 잠깐 담고, 도착 화면이 ID 가 맞을 때 한 번 보여 주고 지운다 — 개인정보·비밀 값은 담지 않는다 (본보기: `order-form.js` `goDetail` → `order-detail.js` `readFlash`)
- **입력 줄 표(품목 여러 줄)**: 줄 상태는 JS 배열에 두고, 입력할 때는 그 줄의 금액·경고만 갱신(줄 전체를 다시 그리면 커서가 사라짐), 추가·삭제 때만 다시 그린다. 서버 오류 `errors[].field` 의 `items[n].x` 로 해당 줄·칸을 강조(`aria-invalid`, `.is-error`). 화면 금액은 미리보기 — 요청엔 금액을 보내지 않는다 (본보기: `order-form.js`, `order-detail.js` `showOrderError`)
- **인쇄 문서 화면**(거래명세서 등): 예외적으로 서버(Thymeleaf)가 내용까지 그린다 — 사이드바·상단 바 없이 `head`·스크립트만 조립, 화면 전용 도구 줄은 `.no-print`, A4 는 `app.css` 20절(`@page`, `@media print`, 둘째 장 `break-before: page`). 숫자는 `#numbers.formatInteger(v, 1, 'COMMA')`, 날짜는 `#temporals.format`. 같은 칸 묶음은 같은 템플릿의 `th:fragment` 를 `th:block th:if="${false}"` 로 감싸 두고 `~{this :: 조각(...)}` 로 재사용 (본보기: `templates/sales/statement.html`)
- **막대 차트**(대시보드 — 라이브러리·SVG 없이): 최댓값 대비 비율을 0~20 단계로 바꿔 `data-level` 에 넣으면 `app.css` 21절의 `[data-level="n"] { --level: n×5%; }` 가 막대 높이(`.bar-chart .bar-fill`)·너비(`.hbar .bar-fill`)를 정한다. CSP 가 style 속성을 막아 값을 직접 넣지 않는다. SVG 는 JS 에 SVG 이름공간 주소가 들어가 외부 주소 검사(`TemplateSecurityRulesTest`)에 걸려 쓰지 않는다. 정확한 값은 `title`·`.sr-only` 글자로 (본보기: `dashboard/index.js` `level`·`dayBar`, 단계 수 일치는 `DashboardControllerTest#barLevelsMatchBetweenScriptAndCss`)
- **여러 API 를 부르는 요약 화면**: 칸마다 따로 `silent: true` 로 불러 실패한 칸에만 안내 문구(공통 알림 남발 방지), `Promise.allSettled` 로 [새로고침] 버튼을 다시 켠다. "오늘" 이 필요한 조회는 서버가 준 기준일(`baseDate`)로 계산 — PC 시계와 무관 (본보기: `dashboard/index.js` `loadAll`)
- **다른 화면에서 조건을 걸어 목록 열기**: 목록 JS 가 시작할 때 `URLSearchParams` 로 허용 값만 받아 검색 칸에 반영하고, [초기화] 때 주소의 그 조건도 `history.replaceState` 로 지운다. 숫자를 세어 보여 준 화면과 같은 기준이 되게(예: 날짜 무관 미확정 수 → 기간 비움) (본보기: `orders.js` `applyStatusParam`·`?customerId=`, `inventories.js` `?belowSafety=true`)
- **화면 컨트롤러에서 "대상 없음"**: `BusinessException` 은 화면 요청에서 500 이 되므로 `ResponseStatusException(NOT_FOUND)` 으로 바꿔 공통 404 오류 화면으로 (본보기: `SalesOrderPageController.statementPage`)
- DOM: `createElement` + `textContent` 만 (`innerHTML` 금지). 이벤트는 `addEventListener` (인라인 금지)
- 대화상자: 브라우저 기본 `<dialog class="dialog">`(넓게: `.dialog-wide`) + `showModal()`, 닫기 버튼 `data-dialog-close` (`ui.bindDialogClose()`)
- 숨김은 `hidden` 속성 — `app.css` 의 `[hidden] { display: none !important; }` 가 `display` 를 지정한 클래스(`.form-grid`·`.alert` 등)보다 우선한다
- 부모-자식 목록(상품-옵션): 부모 행 + [▶] 펼치기로 자식 행(`.option-row`). 펼침 상태는 JS 의 `Set` 에 두고 마지막 응답으로 다시 그린다(펼칠 때마다 재조회하지 않음). 역할별 칸(매입가)은 응답에 값이 있을 때만 그린다 (본보기: `products.js`)
- CSS: `static/css/app.css` 의 기존 클래스 우선 — `.card`, `.btn(-primary|-secondary|-ghost|-danger|-sm)`, `.form`, `.form-field`, `.input`, `.form-error`, `.form-hint`, `.form-warning`, `.toolbar`, `.table`, `.table-card`, `.pagination`, `.tag(-success|-danger|-warning|-info|-muted)`, `.alert-warning`, `.dialog`, (T03-04) `.form-grid(-3|-full)`, `.form-section`, `.form-check`, `.form-optional`, `.col-num`·`.col-code`·`.col-muted`, `.btn-icon`, `.btn-danger-text`, `.sr-only`, `.page-header-actions`, (T05-04·T06-04) `.summary-card`, `.filter-chip`, `.detail-list`, `.ac-field`·`.ac-list`, `.row-problem`. 새 스타일은 **새 섹션 번호**로 파일 끝에 추가
- 일회성 비밀 값(임시 비밀번호 등)은 전용 대화상자에서만 보여 주고 닫으면 지운다
- **목록 화면 순서**: 머리말(`.page-header`) → 검색 줄(`<form class="toolbar card">`) → 요약 카드(`.summary-card`, 있으면) → 표(`.table-card`) — 검색 줄이 모든 화면에서 같은 자리에 온다. 검색 줄 위에는 카드를 두지 않는다(급한 경고 `.alert` 만 허용). 검색 줄 `<form>` 에는 `th:fragment="search"` — 사용 설명서 화면 그림이 이 조각을 그대로 불러온다(`<div class="mock-screen" inert><form th:replace="~{화면 :: search}"></form></div>`, 공통·화면이 바뀌면 설명서도 같이 바뀜). 검색 줄 체크박스는 `<label class="form-check toolbar-check">` (칸·버튼과 같은 줄). **칸 크기는 CSS 가 칸 종류로 정한다** — 글자 칸 200px·날짜 150px·고르는 칸 보기 글자에 맞춤, [조회]·[초기화] 는 오른쪽 끝 (`app.css` 검색 줄 규칙) → 화면에서 칸 폭을 따로 정하지 않는다. 칸이 5개를 넘으면 1366px 화면에서 버튼이 다음 줄로 갈 수 있으니 헤드리스 크롬으로 확인. 본보기 `templates/sales/orders.html`, 가드 `ToolbarMarkupTest` (2026-12-11 사용자 지시)

---
