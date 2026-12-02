# 10. 개발 가이드 — AI 개발·유지보수 하네스

> **주 독자: 이 저장소에서 코드를 작성하는 AI.** 사람(검토자)도 같은 문서로 구조를 파악한다.
> 기준: **지금 코드** (2026-12-02, T02-03 완료 시점). 구조·패턴이 바뀌면 이 문서를 같은 커밋에서 고친다 (8장).
>
> | 언제 | 무엇을 읽나 |
> |---|---|
> | 작업 시작 전 (매번) | `CLAUDE.md`(규칙) → 이 문서 1~3장(지도·구조·공통 부품) → 해당 레시피(4~5장) |
> | 테스트를 쓸 때 | 6장 |
> | 빌드·테스트가 예상과 다르게 실패할 때 | **먼저 `docs/11-troubleshooting.md` 검색** → 없으면 원인 분석 후 그 문서에 추가 |
> | 보안·인증 코드를 건드릴 때 | 7장 불변 규칙 + `docs/02-architecture.md` 4장 |

---

## 1. 하네스 지도 — AI 가 따르는 장치

| 층 | 장치 | 역할 |
|---|---|---|
| 규칙 | `CLAUDE.md` | 절대 규칙(한글, 푸시 금지, 승인 항목, 비밀 값, 서버 직접 기동 금지 등), 기술 스택, 코딩 규칙 |
| 절차 | `.claude/skills/mirae-task/SKILL.md` | task 수행 순서: 계획·승인 → 브랜치 → 구현 → 테스트 → 빌드 → 기록 → 커밋 → 보고 |
| 지식 (현재) | **이 문서**, `docs/02~09`, `docs/menus/`, `docs/tables/` | 지금 구조, 만드는 법, 설계 규칙 |
| 지식 (함정) | **`docs/11-troubleshooting.md`** | 겪었던 실패의 증상 → 원인 → 해결 |
| 지식 (이력) | `docs/tasks/{TaskID}.md`, `docs/test-reports/*.html` | 결정 이유·대안, 실제 테스트 실행 증거 |
| 자동 가드 | 아래 테스트들 (빌드 실패로 강제) | 규칙을 사람 기억이 아닌 빌드가 지키게 함 |

### 1.1 규칙을 강제하는 테스트 (깨지면 빌드 실패 — 끄거나 약화 금지)

| 테스트 | 막는 것 |
|---|---|
| `config/TemplateSecurityRulesTest` | 템플릿의 인라인 `<script>`·`<style>`·`style=`·`on*=`·`th:utext`·외부 스크립트, JS 의 `innerHTML`·`eval` 등 (CSP·XSS) |
| `config/TableDocsCoverageTest` | 마이그레이션에 있는 테이블의 `docs/tables/{테이블}.md` 누락·DDL 불일치 |
| `global/security/SecurityRulesIntegrationTest` | URL 권한(비로그인 401, 관리자 경로 403, 본인 정보 경로 허용) |
| `global/config/SecurityHeadersTest` | 화면·API 오류·정적 파일 응답의 보안 헤더(CSP 등) |
| `global/security/CsrfRealServerIntegrationTest` | **실제 서버**에서 CSRF 쿠키·토큰 흐름 (로그인, 로그인 후 화면 → 조회 → 변경 요청) |
| `global/error/*Test` | ProblemDetail 형식(`code`·`timestamp`·`errors` 최상위), 오류 코드의 제목·문구·`type` 규칙, `/error` 응답 |
| `config/EnvFileEncodingTest`, `ProdLoggingPropertiesTest`, `RedisPropertiesTest`, `DevLoginPropertiesTest` | 설정 키·인코딩·운영 로그·제거된 개발 계정이 되살아나지 않음 |
| `support/db/FlywayMigrationTest`, `user/mapper/UserSchemaTest` | 마이그레이션 적용, 제약·권한(로그 테이블 수정·삭제 불가 등) |

### 1.2 빌드 전제
- 로컬 Redis 실행 중 (`brew services start redis`) — 꺼져 있으면 테스트가 **건너뛰지 않고 실패**한다
- PostgreSQL 설치 불필요 — 테스트·개발 실행 모두 embedded PostgreSQL 18 이 자동 기동
- 비밀 값: `~/.mirae/mirae.env` (권한 600) — `MIRAE_JWT_SECRET`, `MIRAE_REDIS_PASSWORD` 등. 저장소에 넣지 않는다
- 명령: `caffeinate -i ./gradlew clean build` (긴 빌드 중 맥 잠자기 방지) → `./gradlew testRecord ...` (`gradle/test-record.gradle`)

---

## 2. 현재 구조 (파일 단위)

```
com.hairlounge.mirae
├─ global/
│  ├─ common/    PageRequest · PageResponse · Sort · SortColumn · SortDirection   (목록 API 공통, T02-01)
│  ├─ config/    SecurityConfig(필터 체인·권한·CSRF·헤더) · AuthConfig(@ConfigurationProperties 등록)
│  │             ClockConfig(Clock 빈) · JwtConfig · RedisConfig · RedisConnectionChecker
│  │             devdb/ LocalDevDatabaseConfig·Starter·MiraeDatabaseBootstrap (local 전용 embedded DB)
│  ├─ error/     ErrorCode · BusinessException · FieldErrorDetail · ProblemDetailFactory
│  │             GlobalExceptionHandler(API 예외 → ProblemDetail) · GlobalErrorController(/error)
│  └─ security/  JwtAuthenticationFilter · PasswordChangeRequiredFilter · SecurityErrorHandler(401/403)
│                LoginUser(인증 주체) · PasswordPolicy · jwt/JwtProvider·AccessTokenClaims·JwtProperties
└─ domain/
   ├─ auth/      로그인·세션·토큰·접속기록
   │   api/AuthApiController   web/LoginPageController
   │   service/ LoginService · AuthSessionService(매 요청 인증·재발급·로그아웃) · SessionStore/RedisSessionStore(Lua)
   │            LoginRateLimiter · LoginHistoryRecorder(REQUIRES_NEW) · AuthCookieWriter · SecureTokens · ClientInfo
   │   mapper/LoginHistoryMapper   domain/LoginEventType·LoginFailReason
   ├─ user/      계정·비밀번호·사용자 관리
   │   api/ UserMeApiController(/api/v1/users/me) · UserAdminApiController(/api/v1/users, ADMIN)
   │   web/ MyPasswordPageController(/my/password) · UserAdminPageController(/admin/users)
   │   service/ UserQueryService · UserCommandService · PasswordChangeService · TemporaryPasswordGenerator · InitialAdminBootstrap
   │   mapper/ UserMapper · PasswordHistoryMapper · UserInsertParam · UserSearchCondition
   │   domain/ AppUser · UserRole · UserStatus · UserSortColumn     dto/ 요청·응답 record
   └─ dashboard/ web/DashboardController

src/main/resources
├─ application.yml (공통·mirae.* 정책값) / application-local.yml / application-prod.yml
├─ db/migration/  V1__create_schema.sql · V2__create_app_user_and_login_history.sql
├─ mapper/{auth,user}/*.xml
├─ templates/ fragments/layout.html · auth/login · dashboard/index · user/password · user/admin-users · error/4xx·5xx
└─ static/ css/app.css(섹션 번호로 구분) · js/common/{api,notify}.js · js/{auth,dashboard,user}/*.js
```

**구현된 테이블**: `app_user`, `password_history`, `login_history` (명세: `docs/tables/`). 나머지는 `docs/08-table-spec.md` 의 설계 기준.

---

## 3. 공통 부품 — 새로 만들지 말고 이것을 쓴다

### 3.1 오류 응답
- 업무 오류: `throw new BusinessException(ErrorCode.XXX)` → `GlobalExceptionHandler` 가 ProblemDetail(`type·title·status·detail·instance·code·timestamp·errors`)로 변환
- 필드별 사유가 여러 개: `new BusinessException(ErrorCode.INVALID_INPUT, null, List.of(new FieldErrorDetail("field", "사유")))` — 사유에 **입력값(비밀번호 등)을 넣지 않는다**
- 새 코드는 `global/error/ErrorCode` 에 상태별 구역에 추가 (`USER_NOT_FOUND`, `LOGIN_ID_DUPLICATED` 처럼 도메인 접두어). 문구는 사용자에게 보이는 한글
- `@Valid` 실패·잘못된 파라미터 타입·제약 위반은 자동으로 400 `INVALID_INPUT` + `errors[]`
- DB 유일 제약 위반(`DuplicateKeyException`)은 공통 409 — 의미 있는 코드가 필요하면 서비스에서 사전 확인 + 잡아서 도메인 코드로 (본보기: `UserCommandService.create`)
- **401 은 "로그인 필요"에만** 쓴다. 화면 공통 JS 가 401 을 받으면 로그인 화면으로 보낸다 (예: 현재 비밀번호 틀림은 400) → TS-020

### 3.2 목록 API (페이지·정렬)
- 컨트롤러: `page`(기본 0, `@Min(0)`), `size`(기본 `PageRequest.DEFAULT_SIZE`, `@Min(1) @Max(PageRequest.MAX_SIZE)`), `sort`(문자열) → `new PageRequest(page, size)`
- 정렬: 도메인별 허용 목록 enum(`implements SortColumn`) + `Sort.parse(sort, XxxSortColumn.class, DEFAULT_SORT)` → 허용 외 400
- Mapper XML: 정렬 컬럼은 `<choose><when test="sort.column().name() == 'LOGIN_ID'">login_id</when>…` — **`${}` 절대 금지**. 같은 값 정렬 고정용 `, pk ASC` 추가, NULL 위치 명시
- 응답: `PageResponse.of(content, pageRequest, total)` — 0건이면 목록 조회 생략
- 검색어 LIKE: 서비스에서 `\ % _` 이스케이프 + XML `ILIKE '%' || #{kw} || '%' ESCAPE '\'` (본보기: `UserQueryService.toLikePattern`)
- 본보기: `UserAdminApiController.list` → `UserQueryService.search` → `UserMapper.xml#searchWhere·search·count`

### 3.3 로그인 사용자 · 시간 · 권한
- 컨트롤러에서 로그인 사용자: `@AuthenticationPrincipal LoginUser actor` → `actor.userId()`, `role()`, `sessionId()`
- 현재 시각은 **`Clock` 빈 주입** (`OffsetDateTime.now(clock)`) — 테스트에서 고정 시계 사용. `now()` 직접 호출 금지
- 권한: URL 규칙은 `SecurityConfig.authorizeHttpRequests` (관리자 `/admin/**`, `/api/v1/users/**`). 기능별 세부 권한은 컨트롤러 `@PreAuthorize("hasRole('ADMIN')")` (이중 방어)
- 등록자·수정자: 테이블의 `created_by`/`updated_by` 에 `actor.userId()`

### 3.4 세션·인증 (건드리기 전 7장 확인)
- 사용자 로그인 강제 종료: `SessionStore.deleteAllForUser(userId, keepSessionIdOrNull)` — 역할·상태 변경, 비밀번호 초기화/변경, 재사용 탐지에서 사용
- 토큰에 담긴 값(역할·이름·비밀번호 변경 필요)이 바뀌면 → 세션 종료(다시 로그인)하거나 새 Access Token 발급 (본보기: `UserMeApiController.changePassword`)
- 접속기록: `LoginHistoryRecorder` (별도 트랜잭션, 실패해도 업무 계속)

### 3.5 MyBatis
- SQL 은 `src/main/resources/mapper/{도메인}/*.xml`, 바인딩 `#{}` 만
- record DTO 로 바로 조회 가능 (생성자 인자명 = 컬럼 camelCase). 목록은 필요한 칼럼만 담은 응답 record 로 (해시 등 민감 칼럼은 읽지도 않기)
- `<if test>` 안에서 record 값은 **메서드 호출 형태** `cond.role() != null` → TS-012
- 생성 키가 필요한 INSERT 는 setter 있는 Param 클래스 (`UserInsertParam`, `useGeneratedKeys`)
- 동시성이 걸린 불변 조건(예: "관리자 최소 1명")은 `SELECT … ORDER BY pk FOR UPDATE` 로 잠근 뒤 판단 (본보기: `UserMapper#lockActiveAdmins`)
- 마스터 데이터는 물리 삭제 대신 상태값/`is_deleted`

### 3.6 화면 (Thymeleaf + JS)
- 골격: `templates/{도메인}/*.html` — `fragments/layout :: head('제목')`, `topbar`, `sidebar('메뉴키')`, `scripts` 조립 (본보기: `templates/user/admin-users.html`)
- 사이드바 메뉴 활성화: `layout.html` 의 "준비 중" `<span>` 을 `<a class="nav-link" th:classappend="${active == '키'} ? 'is-active'" …>` 로 교체
- 데이터: `static/js/{도메인}/*.js` 에서 `window.api.get/post/put/patch/delete(url, body, { query, silent })`
  - CSRF 헤더 자동, 401 → 로그인 화면, 403 `PASSWORD_CHANGE_REQUIRED` → 비밀번호 변경 화면, 그 외 오류는 공통 알림 (`silent: true` 면 화면에서 직접 표시)
  - 오류 객체: `e.status`, `e.code`, `e.detail`, `e.errors[{field, reason}]`
- 알림: `window.notify.success|info|error(message, title?)`
- DOM: `createElement` + `textContent` 만 (`innerHTML` 금지). 이벤트는 `addEventListener` (인라인 금지)
- 대화상자: 브라우저 기본 `<dialog class="dialog">` + `showModal()`, 닫기 버튼 `data-dialog-close`
- CSS: `static/css/app.css` 의 기존 클래스 우선 — `.card`, `.btn(-primary|-secondary|-ghost|-danger|-sm)`, `.form`, `.form-field`, `.input`, `.form-error`, `.form-hint`, `.form-warning`, `.toolbar`, `.table`, `.table-card`, `.pagination`, `.tag(-success|-danger|-warning|-info|-muted)`, `.alert-warning`, `.dialog`. 새 스타일은 **새 섹션 번호**로 파일 끝에 추가
- 일회성 비밀 값(임시 비밀번호 등)은 전용 대화상자에서만 보여 주고 닫으면 지운다

---

## 4. 레시피 — 메뉴 하나(CRUD) 추가하기

> 본보기: **사용자 관리**(T02-01~03). 상품·거래처·판매 등 대부분 이 순서를 따른다. 단계마다 해당 본보기 파일을 열어 구조를 맞춘다.
> 한 task = 한 기능. 보통 ① 스키마+조회 API ② 변경 API ③ 화면 으로 나눈다.

| # | 할 일 | 만들/고칠 파일 | 본보기 |
|---|---|---|---|
| 0 | 설계 확인: 메뉴 문서의 기능 ID·규칙·API·권한·시나리오, 테이블 정의서 | `docs/menus/Mxx`, `docs/08-table-spec.md` | — |
| 1 | (스키마 필요 시 · **승인 필요**) 마이그레이션 + 테이블 문서 | `db/migration/V{n}__*.sql`, `docs/tables/{테이블}.md`, `docs/tables/README.md` | `V2__…sql`, `docs/tables/app_user.md` |
| 2 | 도메인 모델·enum | `domain/{d}/domain/` | `AppUser`, `UserStatus`, `UserSortColumn` |
| 3 | Mapper 인터페이스 + XML | `domain/{d}/mapper/`, `resources/mapper/{d}/` | `UserMapper` + `UserMapper.xml` |
| 4 | 요청·응답 DTO (record, 검증 어노테이션, 민감값 `toString` 마스킹) | `domain/{d}/dto/` | `UserCreateRequest`, `UserSummaryResponse`, `UserCreateResponse` |
| 5 | 서비스 — 조회(`@Transactional(readOnly = true)`)·변경 분리, 규칙은 서비스에 | `domain/{d}/service/` | `UserQueryService`, `UserCommandService` |
| 6 | 오류 코드 | `global/error/ErrorCode` | `USER_NOT_FOUND`, `LOGIN_ID_DUPLICATED` |
| 7 | REST 컨트롤러 — 201+Location / 200 / 204, `@Valid`, `@PreAuthorize` | `domain/{d}/api/` | `UserAdminApiController` |
| 8 | (권한 규칙이 새로 필요하면 · **승인 필요**) URL 규칙 | `global/config/SecurityConfig` | — |
| 9 | 화면 컨트롤러 + 템플릿 + JS + 메뉴 링크 + CSS | `domain/{d}/web/`, `templates/{d}/`, `static/js/{d}/`, `layout.html`, `app.css` | `UserAdminPageController`, `admin-users.html`, `admin-users.js` |
| 10 | 테스트 (6장 표대로) | `src/test/...` | 같은 이름의 `*Test` |
| 11 | 문서: 메뉴 문서(구현 규칙), `04-api-spec`, `05`(해당 ISMS 항목), 로드맵, 작업 기록, 테스트 기록 | `docs/...` | `docs/tasks/T02-02.md` |

**완료 체크리스트** (보고 전에 스스로 확인)
- [ ] 응답에 해시·비밀 값 없음 (테스트로 `doesNotExist` 확인)
- [ ] 정렬·검색에 `${}` 없음, LIKE 이스케이프
- [ ] 변경 API: 비로그인 401, 권한 없음 403, CSRF 없음 403 테스트
- [ ] 화면: `CsrfRealServerIntegrationTest` 에 "화면 → JS 조회 → 변경 요청" 흐름 추가
- [ ] 토큰에 담긴 값을 바꾸는 기능이면 세션 종료/새 토큰 처리 (3.4)
- [ ] 일부러 고장 내기로 핵심 테스트가 실패하는지 확인 → 원복 → **전체 clean build** → `testRecord`
- [ ] 테스트 후 Redis 15번 DB 남은 키 0개
- [ ] 이 문서·`11-troubleshooting.md` 갱신 필요 여부 확인 (8장)

---

## 5. 작은 레시피

### 5.1 테이블 추가·변경 (승인 필요)
1. `V{다음번호}__{설명}.sql` — 식별자 `IDENTITY`, 일시 `TIMESTAMPTZ`, 코드값 `VARCHAR + CHECK`(Java enum 이름과 같게), 금액 `NUMERIC(12,0)`
2. 앱 계정 권한은 V1 의 `ALTER DEFAULT PRIVILEGES` 로 자동. 로그 테이블은 `REVOKE UPDATE, DELETE … FROM ${appUser}`
3. `docs/tables/{테이블}.md` (개요 → 컬럼 → 제약 → 인덱스 → 권한 → DDL → 변경 이력) — DDL 은 마이그레이션과 **글자까지 같게** (`TableDocsCoverageTest`)
4. enum ↔ CHECK 제약 일치 테스트 (본보기: `LoginHistoryMapperTest.allEnumValuesAcceptedByDb`)

### 5.2 설정값 추가
- 정책값은 `application.yml` 의 `mirae.*` + `@ConfigurationProperties` record (생성자에서 검증 → 잘못된 값이면 기동 실패). 등록은 `AuthConfig` 처럼 `@EnableConfigurationProperties`
- 비밀 값은 `${ENV_NAME}` 참조만, 실제 값은 `~/.mirae/mirae.env`. 설정 키가 실제로 적용되는지 테스트로 고정 (Spring Boot 4 는 잘못된 키를 조용히 무시 → TS-001)

### 5.3 새 의존성 (승인 필요)
- Boot 관리 버전 우선, Jackson 3(`tools.jackson`) 호환 확인 → TS-004. `CLAUDE.md` 6장 "승인된 추가 의존성" 에 기록

---

## 6. 테스트 작성 기준

| 대상 | 방식 | 본보기 | 주의 |
|---|---|---|---|
| 서비스 | JUnit 5 + Mockito (`mock()`), 고정 `Clock`, 비밀번호는 `NoOpPasswordEncoder` | `UserCommandServiceTest` | 정상·예외·호출 순서(`InOrder`)·호출 안 함(`never`) 모두. MyBatis 생성 키는 Mock 이 안 채움 → TS-031 |
| Mapper | `@MybatisTest` + `@AutoConfigureTestDatabase(replace = NONE)` + `@UseEmbeddedPostgres` | `UserSearchMapperTest` | **DB 는 테스트 클래스 간 공유** — 다른 테스트가 커밋한 행이 있다. 고유 접두어로 내 데이터만 조회 → TS-033. 트랜잭션 내 `now()` 동일 → TS-034 |
| REST 컨트롤러 | `@WebMvcTest(X.class)` + `@Import({SecurityConfig, AuthConfig, AuthCookieWriter})` + `@MockitoBean AuthSessionService` | `UserAdminApiControllerTest` | 인증 주체는 `.with(authentication(token(LoginUser)))`. `csrf()` 도우미는 실제 쿠키 흐름을 검증하지 않음 → TS-021 |
| 화면 컨트롤러 | 위와 같음 + `@WithMockUser(roles=…)` | `UserAdminPageControllerTest` | 렌더링 HTML 속성 순서에 의존하지 않기 → TS-041 |
| 흐름 통합 | `@SpringBootTest` + `@AutoConfigureMockMvc` + `@UseEmbeddedPostgres`, `spring.data.redis.database=15`, `mirae.auth.rate-limit-delay=0s` | `UserAdminIntegrationTest`, `TokenLifecycleIntegrationTest` | 실제 로그인 API 로 쿠키 획득, 요청마다 다른 IP(요청 한도 회피). 만든 Redis 키는 모두 `@AfterEach` 에서 삭제 |
| CSRF·쿠키 | `@SpringBootTest(RANDOM_PORT)` + JDK HttpClient + CookieManager | `CsrfRealServerIntegrationTest` | 화면 기능마다 흐름 1개 추가 |
| Redis 구현 | `@DataRedisTest(properties = "spring.data.redis.database=15")` | `RedisSessionStoreTest` | 고유 접두어 키, 종료 시 삭제, `FLUSHDB`/`FLUSHALL` 금지 |

- 메서드명은 영문, `@DisplayName` 은 한글로 의도·기대 결과
- **테스트를 삭제·`@Disabled`·단언 약화로 통과시키지 않는다.** 기존 테스트 기대값이 의도적으로 바뀌면(예: 404 → 200) 이유를 작업 기록에 적고 더 엄격하게 바꾼다
- 실패하면 "제품 결함인가, 테스트 작성·데이터 문제인가"를 먼저 구분하고 `failures` 메모에 분류해 남긴다
- 일부러 고장 내기: 핵심 규칙 1~2개를 무력화 → 테스트 실패 확인 → 원복 (원복은 백업 파일 복사로)

---

## 7. 불변 규칙 — 바꾸면 보안·운영 사고 (바꿔야 하면 승인 + 문서 갱신)

| 규칙 | 이유 / 근거 |
|---|---|
| 인증 쿠키 `MIRAE_AT`/`MIRAE_RT` 는 HttpOnly·SameSite=Strict·세션 쿠키 | 토큰 탈취 방지 (W-4), `AuthCookieWriter` |
| Refresh Token 회전·재사용 판정은 Redis Lua 로 원자 처리, 유예 10초 | 동시 재발급 경쟁 (T01-05), `RedisSessionStore` |
| **CSRF 토큰은 요청마다 교체하지 않는다** (`NullAuthenticatedSessionStrategy`), 로그인 성공 시에만 폐기 | 요청마다 교체하면 화면 토큰이 낡아 모든 변경 요청 403 → TS-022 |
| 로그인 응답의 쿠키는 서블릿 응답에 직접 추가 | `ResponseEntity` 의 `Set-Cookie` 가 다른 쿠키 헤더를 덮어씀 → TS-023 |
| 위조 Access Token 은 재발급하지 않음 (만료·없음만) | JWT 시크릿 교체 시 전원 로그아웃 정책 |
| 역할·상태 변경, 비밀번호 초기화 → 대상 세션 전부 종료 | 토큰에 역할이 있어 즉시 반영 필요 (T02-02) |
| 비밀번호 변경 필요 사용자는 허용 목록 외 전부 차단 (기본 차단) | ISMS A-6, `PasswordChangeRequiredFilter` |
| 로그인 실패·잠금 기록은 롤백되지 않게 (`noRollbackFor`, 접속기록 `REQUIRES_NEW`) | 실패 기록 유실 방지 → TS-030 |
| 계정 존재 여부를 문구·응답 시간으로 노출하지 않음 | ISMS A-5, `LoginService` 가짜 해시 비교 |
| 로그·응답에 비밀번호·토큰·해시 원문 없음, 민감 record 는 `toString` 재정의 | ISMS L-4 |
| 접속기록 테이블은 앱 계정이 수정·삭제 불가 | ISMS L-3 |
| 정렬 컬럼 `${}` 금지 (enum + `<choose>`) | SQL Injection |
| 비밀 값은 저장소 밖 (`~/.mirae/mirae.env`), 커밋 전 비밀값 점검 | CLAUDE.md 규칙 11 |

---

## 8. 이 문서와 문제 해결 모음의 갱신 규칙

| 상황 | 갱신 |
|---|---|
| 새 공통 부품·패턴을 만들었다 (예: 파일 업로드, 엑셀 다운로드) | 이 문서 3장에 사용법 + 본보기 경로 |
| 레시피 순서·본보기가 바뀌었다 | 4·5장 |
| 새 패키지·주요 파일이 생겼다 | 2장 트리 |
| 새 자동 가드 테스트를 만들었다 | 1.1 표 |
| 깨면 안 되는 규칙이 생겼다 | 7장 |
| 예상 못 한 실패를 겪고 원인을 찾았다 (제품 결함·테스트 함정·환경 모두) | `docs/11-troubleshooting.md` 에 새 항목 (같은 커밋) |
| 문서 내용이 코드와 다르다는 걸 발견했다 | 즉시 고치고 작업 기록에 "문서 정정" 으로 남긴다 |
