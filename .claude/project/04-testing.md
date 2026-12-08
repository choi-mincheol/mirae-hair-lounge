# 04. 테스트 작성 기준

> 주 독자: 이 저장소에서 코드를 작성하는 AI (사람 검토자도 같은 문서로 파악) · 기준: 지금 코드 (2026-12-08, T08-01b 완료 시점)
> **언제 읽나**: 테스트를 쓰기 전 (매 기능 개발)
> **언제 고치나**: 테스트 방식·본보기·주의점이 바뀔 때 — 코드와 같은 커밋에서. 목차: [README.md](README.md) · 갱신 규칙: [../harness/maintenance.md](../harness/maintenance.md)

| 대상 | 방식 | 본보기 | 주의 |
|---|---|---|---|
| 서비스 | JUnit 5 + Mockito (`mock()`), 고정 `Clock`, 비밀번호는 `NoOpPasswordEncoder` | `UserCommandServiceTest` | 정상·예외·호출 순서(`InOrder`)·호출 안 함(`never`) 모두. MyBatis 생성 키는 Mock 이 안 채움 → S-031 |
| Mapper | `@MybatisTest` + `@AutoConfigureTestDatabase(replace = NONE)` + `@UseEmbeddedPostgres` | `UserSearchMapperTest` | **DB 는 테스트 클래스 간 공유** — 다른 테스트가 커밋한 행이 있다. 고유 접두어로 내 데이터만 조회 → S-033. 트랜잭션 내 `now()` 동일 → S-034. 합계처럼 전체를 세는 조회는 전후 **차이**로 확인. `JdbcTemplate` 으로 데이터를 바꾼 뒤 같은 조회를 같은 파라미터로 다시 부르면 MyBatis 1차 캐시 결과가 나온다 → 그 사이 `SqlSessionTemplate.clearCache()` (S-043, 본보기 `InventoryMapperTest#valuation`) |
| 스키마(제약) | 위와 같음 + 앱 계정 `JdbcTemplate` 으로 직접 SQL | `ProductSchemaTest`, `UserSchemaTest`, `SalesSchemaTest`(상태 enum ↔ CHECK, 연쇄 삭제), `InventorySchemaTest`(기존 데이터 채우기: 임시 스키마를 이전 버전까지 마이그레이션 → 데이터 → 새 버전 적용 → 확인 → 스키마 삭제, `InventorySchemaTest#v5BackfillsExistingSkus`) | 한 테스트에서 제약 여러 개 확인 시 실패 SQL 은 세이브포인트 도우미(`failureState` — `PROPAGATION_NESTED`)로 → S-011. 코드·이름은 무작위 (공유 DB) |
| REST 컨트롤러 | `@WebMvcTest(X.class)` + `@Import({SecurityConfig, AuthConfig, AuthCookieWriter})` + `@MockitoBean AuthSessionService` | `UserAdminApiControllerTest`, `DashboardApiControllerTest`(역할별 칸) | 인증 주체는 `.with(authentication(token(LoginUser)))`. `csrf()` 도우미는 실제 쿠키 흐름을 검증하지 않음 → S-021. 관리자 전용 GET 은 일반 사용자에게 **잘못된 입력**을 보내도 403 인지 확인 (URL 규칙 — S-042, 본보기 `AuditLogApiControllerTest#permissions`). **필드가 응답에 없음**을 확인할 때 `jsonPath(…).doesNotExist()` 는 값이 null 이어도 통과 → 역할별로 빠지는 칸은 `content().string(not(containsString("필드명")))` → S-044 |
| 화면 컨트롤러 | 위와 같음 + `@WithMockUser(roles=…)` | `UserAdminPageControllerTest`, `DashboardControllerTest`(골격 id·카드 링크·역할별 칸, JS 단계 수 ↔ CSS 규칙 일치를 파일로 확인), `SystemPageControllerTest`(선택지 ↔ enum 값 일치 — `optionsMatchEnums`), `ProductPageControllerTest`(역할별 노출: 일반 사용자 HTML 에 대화상자 없음), `CustomerPageControllerTest`(관리자 표시 요소만 역할별), `SalesOrderPageControllerTest`(경로 ID → `data-order-id`, 숫자 아닌 ID 404, 공통 부품 스크립트가 화면 스크립트보다 앞 — `matchesPattern` 으로 순서 확인 / 서버가 그리는 거래명세서: 서비스·설정 record 를 `@MockitoBean` 으로, 로그인 사용자 ID 가 필요하면 `authentication(LoginUser 토큰)`) | 렌더링 HTML 속성 순서에 의존하지 않기 → S-039. 메뉴를 "준비 중" → 링크로 바꾸면 그 표시를 확인하던 기존 테스트의 기대값을 뒤집는다(삭제 말고 `not(…)` + 링크 확인) |
| 흐름 통합 | `@SpringBootTest` + `@AutoConfigureMockMvc` + `@UseEmbeddedPostgres`, `spring.data.redis.database=15`, `mirae.auth.rate-limit-delay=0s` | `UserAdminIntegrationTest`, `TokenLifecycleIntegrationTest` | 실제 로그인 API 로 쿠키 획득, 요청마다 다른 IP(요청 한도 회피). 만든 Redis 키는 모두 `@AfterEach` 에서 삭제. 상품을 지우는 뒷정리는 **재고 행(`inventory`)부터** 지운다(FK). 재고 이력(`inventory_transaction`)은 앱 계정이 지울 수 없다 — 이력을 만드는 테스트는 지우지 말고 전용 카테고리·고유 코드로 격리 (본보기: `InventoryIntegrationTest`) |
| CSRF·쿠키 | `@SpringBootTest(RANDOM_PORT)` + JDK HttpClient + CookieManager | `CsrfRealServerIntegrationTest` | 화면 기능마다 흐름 1개 추가 (화면 task 완료 체크 — T06-04 에서 빠져 T06-05 에서 판매 흐름 `salesPageFlow` 추가). 조회만 하는 화면(대시보드)은 화면 JS 가 부르는 조회가 모두 200 이고 CSRF 쿠키가 바뀌지 않는지로 (`dashboardPageFlow`). 재고 이력이 생기는 흐름은 지울 수 없어 전용 데이터로 격리 |
| Redis 구현 | `@DataRedisTest(properties = "spring.data.redis.database=15")` | `RedisSessionStoreTest` | 고유 접두어 키, 종료 시 삭제, `FLUSHDB`/`FLUSHALL` 금지 |

- **동시성 확인**(채번 등): 테스트 메서드에 `@Transactional(propagation = NOT_SUPPORTED)` 를 붙여 테스트 트랜잭션 밖에서 여러 스레드가 Mapper 를 부르게 하고(호출마다 커밋), 결과가 겹치지 않는지 확인 → 커밋된 행은 `finally` 에서 직접 지운다. 날짜·코드는 먼 미래·무작위로 (본보기: `DocSequenceMapperTest#concurrentIssuesNeverCollide`)
- **잠금 대기 확인**(동시 수정·확정): 다른 스레드가 `TransactionTemplate` 안에서 행을 `FOR UPDATE` 로 잠그고 상태를 바꾼 채 잠시 머무는 동안 API 를 호출 → 응답이 커밋 뒤의 상태로 판단(409)되고 일정 시간 이상 기다렸는지 확인. 잠금(`FOR UPDATE`)을 빼면 옛 상태를 읽어 다르게 응답하므로 잠금이 진짜 필요함이 드러난다 (본보기: `SalesOrderIntegrationTest#deleteWaitsForConcurrentConfirm`)
- **API 동시 호출**(재고 초과 판매 방지): `ExecutorService` 두 스레드가 `CountDownLatch` 로 동시에 MockMvc 요청 → 상태 코드 조합(200·409)과 최종 재고·이력 건수로 확인 (본보기: `SalesOrderIntegrationTest#concurrentConfirmsNeverOversell`)
- **재고 이력이 생기는 통합 테스트의 정리**: 재고 이력은 앱 계정이 지울 수 없고 옵션을 FK 로 잡는다 — 전용 카테고리·고유 코드로 격리하고, 정리할 때 이력이 없는 옵션·상품·카테고리만 `NOT EXISTS` 조건으로 지운다 (본보기: `SalesOrderIntegrationTest#cleanUp`)
- **응답을 상세 조회가 만드는 서비스**(등록·수정 → `queryService.detail`): 단위 테스트는 상세 조회를 Mock 으로 두고 계산 결과를 **Mapper 에 넘긴 값**(`ArgumentCaptor`)으로 확인한다 (본보기: `SalesOrderCommandServiceTest#savedItems`)
- **감사 로그**(T08-01): 서비스 단위 테스트는 `AuditLogger` 를 Mock 으로 두고 `ArgumentCaptor<AuditChanges>` → `toMap()` 으로 행위·대상·상세(바뀐 항목만, 비밀번호·원문 없음)를 확인, 세션 종료보다 먼저인지 `InOrder`, 업무 실패 시 `verifyNoInteractions(auditLogger)` (본보기: `UserCommandServiceTest#auditRoleChangeBeforeSessions`, `SalesOrderCommandServiceTest#auditSkipsFailedChanges`). 원문 조회는 기록기가 예외를 던지면 원문 없이 예외인지 (`CustomerQueryServiceTest#unmaskFailsClosedWhenAuditFails`). 통합 테스트는 대상 ID 로 `audit_log` 를 조회 — 감사 로그는 앱 계정이 지울 수 없어 남는다 (본보기: `SalesOrderIntegrationTest#audits`). 기록기 자체(같은·별도 트랜잭션, MANDATORY)는 `AuditLoggerTest` — 커밋된 기록은 **소유자 계정**으로 지우고, 소유자 연결은 기본 스키마가 없어 `mirae.audit_log` 처럼 스키마를 붙인다 (P-009)
- **감사 로그 통합 테스트**(T08-01b): 대상별 기록은 `SELECT action … WHERE target_type = ? AND target_id = ? ORDER BY audit_id` 를 `containsExactly` 로 — 행위 순서까지 확인하고, 거절된 요청(403·409·400)이 줄을 만들지 않았음도 같이 드러난다. 새 기록이 생기면 기존 "N줄" 단언이 깨질 수 있다 → 줄 수를 지우지 말고 행위 목록으로 더 엄격하게 바꾼다. JSON 확인은 `detail #>> '{changes,salePrice,after}'` (JDBC 에서 jsonb `?` 연산자는 자리표시자로 읽히므로 `#> … IS NOT NULL` 로) (본보기: `ProductIntegrationTest#auditTrail`)
- **로그 테이블 조회 테스트**(접속기록·감사 로그 — 지울 수 없는 공유 테이블): 아주 먼 미래 날짜(2091·2092년)와 고유 아이디로 내 기록만 거르고, 집계·상위 N 결과는 내 아이디만 골라 확인한다. 실서버 테스트에서 실패 기록이 필요하면 실제 로그인 실패 대신 DB 에 넣는다 — 같은 IP 분당 로그인 제한(20회)에 다른 테스트와 함께 걸릴 수 있음 (본보기: `LoginHistoryMapperTest#repeatedFailures`, `CsrfRealServerIntegrationTest#loginHistoryPageFlow`)
- PostgreSQL JDBC 는 `SMALLINT` 를 `Integer` 로 돌려준다 — `JdbcTemplate` 결과를 비교할 때 `short` 로 기대하지 않는다 (T06-01)
- 메서드명은 영문, `@DisplayName` 은 한글로 의도·기대 결과
- **테스트를 삭제·`@Disabled`·단언 약화로 통과시키지 않는다.** 기존 테스트 기대값이 의도적으로 바뀌면(예: 404 → 200) 이유를 작업 기록에 적고 더 엄격하게 바꾼다
- 실패하면 "제품 결함인가, 테스트 작성·데이터 문제인가"를 먼저 구분하고 `failures` 메모에 분류해 남긴다
- 일부러 고장 내기: 핵심 규칙 1~2개를 무력화 → 테스트 실패 확인 → 원복 (원복은 백업 파일 복사로)

---
