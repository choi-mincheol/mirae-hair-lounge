# 문제 해결 — 이 프로젝트 (미래미용마트 ERP)

> 실패하면 원인을 추측하기 전에 먼저 검색한다: `grep -rn "핵심 단어" .claude/stacks/ .claude/project/troubleshooting/`
> - **스택 공통 함정**(Spring Boot 4·MyBatis·PostgreSQL·Security·Redis·Thymeleaf): [`.claude/stacks/spring-boot4-mybatis-pg/troubleshooting/`](../../stacks/spring-boot4-mybatis-pg/troubleshooting/README.md) — `S-0XX`
> - **이 프로젝트 고유 함정**: 이 파일 아래 — `P-0XX`
> - 새 함정: 프로젝트와 무관한 스택 일반이면 스택 팩에 `S-`, 이 프로젝트에만 해당하면 여기에 `P-` (분류 규칙: `.claude/harness/maintenance.md`)

## 스택 항목 ↔ 이 프로젝트 (출처 · 재발 방지 테스트)
> 이전 번호(TS-0XX)는 작업 기록·테스트 기록에 남아 있는 번호. 스택 팩에는 프로젝트 정보를 넣지 않으므로 출처·재발 방지는 여기서 연결한다.

| 스택 항목 | 이전 번호 | 이 프로젝트 출처 | 재발 방지 (이 프로젝트) |
|---|---|---|---|
| S-001 | TS-001 | T00-03 | `MiraeApplicationTests#jsonResponseDeclaresUtf8Charset` |
| S-002 | TS-002 | T00-04, T00-05 | - |
| S-003 | TS-003 | T00-02, T00-03 | - |
| S-004 | TS-004 | T01-02, T02-02 | - |
| S-005 | TS-005 | T01-07 | `EnvFileEncodingTest` |
| S-006 | TS-006 | T02-02 (`TemporaryPasswordGenerator`) | - |
| S-007 | TS-025 | T00-06 | `SecurityHeadersTest`, `DevLoginPropertiesTest` |
| S-010 | TS-010 | T01-01 | - |
| S-011 | TS-011 | T01-01, T01-08, T03-01, T08-01 | `ProductSchemaTest`(세이브포인트 도우미 `failureState`), `ProductCategoryCommandService`(유일 제약 위반을 제약 이름으로 구분) |
| S-012 | TS-012 | T02-01 | - |
| S-013 | TS-013 | T02-01 | - |
| S-014 | TS-014 | T00-04 | - |
| S-015 | TS-015 | T00-04, T01-01 | - |
| S-016 | TS-016 | T00-04 | - |
| S-020 | TS-020 | T01-06 | - |
| S-021 | TS-021 | T01-04, T01-04-fix1 | `CsrfRealServerIntegrationTest` (화면 기능마다 흐름 추가 — `.claude/project/recipes/new-menu.md` 완료 체크리스트) |
| S-022 | TS-022 | T01-04-fix1 (사용자 신고) | `CsrfRealServerIntegrationTest#authenticatedRequestsKeepCsrfToken` 외 3건 · `.claude/project/01-invariants.md` |
| S-023 | TS-023 | T01-04-fix1 | `CsrfRealServerIntegrationTest#csrfTokenRotatesOnlyOnLoginSuccess` |
| S-024 | TS-024 | T00-03 → T01-04 | `ErrorDispatchIntegrationTest` |
| S-025 | TS-026 | T01-05 | - |
| S-026 | TS-027 | T01-06, T02-02 | - |
| S-027 | TS-061 | T01-05 | - |
| S-030 | TS-030 | T01-03, T01-08 | `LoginFlowIntegrationTest`, `LoginHistoryRecorderTest#usesRequiresNew` |
| S-031 | TS-031 | T02-02 | - |
| S-033 | TS-033 | T02-01, T02-02 | `UserSearchMapperTest`(고유 접두어) |
| S-034 | TS-034 | T02-01 | - |
| S-035 | TS-035 | T01-05, T01-06, T01-08 | P-003 참고 |
| S-036 | TS-037 | T01-05 | - |
| S-037 | TS-038 | T01-04 | - |
| S-038 | TS-040 | T02-01, T00-06(화면 본문 문구 오탐) | - |
| S-039 | TS-041 | T02-03 | - |
| S-040 | TS-039 | T00-05 | - |
| S-041 | - | T00-09, T11-03(실행 구성 고장 내기) | `HarnessDocsTest`, `RunConfigurationTest` (빌드 명령이 `clean build` 라 정식 빌드에서는 해당 없음 — 문서·`.run/` 만 고치고 단독 실행할 때 `--rerun`) |
| S-042 | - | T03-01 (일부러 고장 내기 중 발견) | `SecurityRulesIntegrationTest#productMenuWritesRequireAdmin` |
| S-045 | - | T11-01 (전체 빌드 중 발견 — MockMvc 통합 테스트에 `SESSION` 쿠키) | `LoginFlowIntegrationTest#successfulLogin`, `CsrfRealServerIntegrationTest#loginPageIssuesCsrfCookieAndMeta` |
| S-046 | - | T11-01 (전체 빌드 중 발견 — 변조 쿠키 테스트가 가끔 500) | `SessionIdCookieSerializer`, `SecurityRulesIntegrationTest#tamperedSessionCookieRejected`, `SessionIdCookieSerializerTest` |
| S-043 | - | T03-02 (설계 중 예상 → 속성 제거로 실패 확인) | `ProductCategoryMapper.xml#nextProductSeq`, `ProductMapperTest#nextProductSeq` |
| S-044 | - | T07-01 (일부러 고장 내기 중 발견) | `DashboardApiControllerTest#user` |
| S-050 | TS-050 | T00-03 | - |
| S-051 | TS-051 | T00-06 | `TemplateSecurityRulesTest` |
| S-052 | TS-052 | T00-03 | - |
| S-060 | TS-060 | T01-03 | - |
| S-061 | TS-062 | T00-05 | - (T11-02 에서 Redis 삭제 — 함정 기록만 유지) |
| S-070 | TS-070 | T00-04 | - |
| S-071 | TS-073 | T00-04 | - |
| S-017 | - | T02-01 | `UserSearchMapperTest#sorting`, `PagingTest#sortRejectsUnknown` |
| S-018 | - | T02-01 | `UserQueryServiceTest#likePatternEscapes`, `UserSearchMapperTest#wildcardsAreLiteral` |
| S-019 | - | T02-02 | `UserMapperTest#lockActiveAdmins`, `UserCommandServiceTest#demoteWhenAnotherAdminExists` |
| S-028 | - | T01-02 | - (T11-01 에서 JWT 삭제 — 함정 기록만 유지) |
| S-029 | - | T00-06 | `DashboardControllerTest`(meta 토큰) |
| S-032 | - | T01-03 | `LoginServiceTest#unknownLoginIdFailsLikeWrongPassword` |
| S-053 | - | T02-03 | - |
| S-072 | - | T00-04 | `LocalDevDatabaseConfigTest` |
| S-073 | - | T08-02b | - (`HarnessDocsTest` 가 막아 줌 — 지침 표기 규칙) |

## 이 프로젝트 고유 항목

### P-001 테스트 실행 기록(HTML)이 부분 실행 결과로 남았다
- **증상**: `testRecord` 로 만든 기록의 테스트 수가 전체보다 적음
- **원인**: 직전 실행이 "일부러 고장 내기" 같은 부분 실행(`--tests`)이었음 — `testRecord` 는 마지막 실행 결과를 기록
- **해결**: `testRecord` 직전 실행은 반드시 전체 clean build — `CLAUDE.md` 11장의 OS 별 빌드 명령 (`gradle/test-record.gradle`)
- **출처**: T01-04 (기록 정정 커밋)

### P-002 로그인 통합 테스트가 갑자기 401
- **원인**: IP 당 분당 20회 로그인 요청 제한 + 1초 지연 (`LoginRateLimiter`, `mirae.auth.rate-limit-*`)
- **해결**: 테스트 속성 `mirae.auth.rate-limit-delay=0s`, 요청마다 다른 `remoteAddr` (`r.setRemoteAddr("xx-" + UUID)`)
- **출처**: T01-03

### P-003 테스트 후 Redis 15번 DB 에 키가 남는다 — **해당 없음 (T11-02 에서 Redis 삭제)**
- 로그인 세션은 PostgreSQL(테스트마다 새 embedded DB), 로그인 요청 제한은 앱 메모리라 정리할 외부 데이터가 없다. 번호는 작업 기록에 남아 있어 유지

### P-004 health 테스트가 "expected 200 but was 503" — **해당 없음 (T11-02 에서 Redis 삭제)**
- 이전 원인은 로컬 Redis 꺼짐. 지금 health 는 DB 만 보며, 테스트 DB 는 자동으로 뜬다. 다시 503 이면 DB 기동 실패 로그부터 본다 (S-070)

### P-005 개발 서버 기동 시 DB 포트 사용 중 (S-070)
- **해결**: `LocalDevDatabaseStarter` 가 기동 로그에 남은 PID·종료 방법을 안내하고 중단 — 확인 후 종료. 서버 종료는 IntelliJ Stop 한 번
- **출처**: T00-04

### P-006 AI 가 서버를 직접 띄워 확인하려 함
- **규칙**: AI 는 `bootRun` 등으로 서버를 띄우지 않는다 (CLAUDE.md 규칙 5, 사용자 지시 2026-12-01). 검증은 자동 테스트(필요하면 RANDOM_PORT 실제 서버 테스트), 사람 확인은 IntelliJ `MiraeApplication` 실행 안내

### P-007 커밋에 비밀 값이 섞일 위험
- **해결**: 커밋 전 `git diff --cached` 에서 `~/.mirae/mirae.env` 에 있는 **모든 값**과 개발 비밀번호가 0건인지 확인 — 명령은 `CLAUDE.md` 11장 "비밀 값 점검 대상" (SKILL 7단계, 하네스 원칙)

### P-008 `mirae.env` 의 한글 값(관리자 이름 등)이 깨진다 (S-005 적용)
- **해결**: `application-local.yml` 의 `spring.config.import: optional:file:${user.home}/.mirae/mirae.env[.properties][encoding=utf-8]`
- **재발 방지**: `EnvFileEncodingTest`
- **출처**: T01-07

### P-009 소유자 계정 연결로 SQL 을 실행하면 `relation "…" does not exist` (bad SQL grammar)
- **증상**: 테스트에서 `EmbeddedPostgresTestDatabase.get().ownerDataSource()` 로 `DELETE FROM audit_log …` → BadSqlGrammarException
- **원인**: 앱 연결은 `spring.datasource.hikari.schema: mirae` 로 기본 스키마가 잡히지만, 테스트용 소유자 연결은 그 설정이 없어 기본 검색 경로(`public`)에서 테이블을 찾는다
- **해결**: 소유자 연결의 SQL 에는 스키마를 붙인다 — `mirae.audit_log`, `mirae.flyway_schema_history`
- **재발 방지**: `04-testing.md` 감사 로그 항목, 본보기 `AuditLoggerTest#cleanUp`
- **출처**: T08-01

### P-010 화면 JS 를 가짜 화면·임시 문구로만 확인해서 실제 화면의 결함을 놓침
- **증상**: 사용 설명서 찾기에서 "재고조정" 을 치면 정작 재고 관리 절이 빠지고, 지나가듯 언급한 절만 남음. 목차로 아래 절에 가면 좌측 메뉴가 화면 위로 밀려 사라짐. 화면마다 좌측 메뉴 줄 수가 달라짐 — 자동 테스트·JS 확인은 모두 통과한 상태에서 사용자가 발견
- **원인**: JS 확인을 node 가짜 DOM 과 내가 지어낸 짧은 문구로 했다 (그 문구엔 찾는 말이 들어 있어서 통과). 긴 화면의 스크롤·화면 간 메뉴 차이는 가짜 DOM 이 재현하지 못한다
- **해결**: 찾기를 제목·핵심어(`data-keywords`) 우선으로 바꾸고, 좌측 메뉴를 화면에 고정(`.sidebar` sticky), 메뉴 줄은 모든 화면에서 같게
- **재발 방지**: 화면 JS·배치 변경은 **테스트가 그린 실제 HTML** 을 저장소 CSS·JS 로 헤드리스 크롬에 띄워 실제 문구로 동작·위치를 숫자로 확인한다 (임시 테스트로 HTML 을 저장소 밖에 저장 → 확인 후 임시 테스트 삭제). 메뉴 줄 수·핵심어는 `HelpPageControllerTest`·`HelpCoverageTest` 가 막는다
- **출처**: T10-01 (수정 커밋)

## P 항목 추가 형식
```markdown
### P-0XX 한 줄 증상
- **증상** / **원인** / **해결** / **재발 방지**(테스트·규칙) / **출처**(TaskID)
```
스택 일반 함정을 새로 겪었으면 스택 팩에 `S-` 항목을 추가하고, 위 표에 한 줄(출처·재발 방지) 추가한다.
