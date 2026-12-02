# 11. 문제 해결 모음 (Troubleshooting)

> **주 독자: 이 저장소에서 코드를 작성하는 AI.** 빌드·테스트·실행이 예상과 다르게 실패하면 **원인을 추측하기 전에 이 문서를 먼저 검색**한다.
> 새 함정을 겪으면 원인을 확인한 뒤 같은 커밋에서 항목을 추가한다 (형식은 맨 아래).
>
> 검색 요령: 오류 메시지의 핵심 단어(예: `NoSuchMethodException`, `25P02`, `403`, `charset`)나 증상(예: "한글 깨짐", "권한 없음")으로 찾는다.

## 목차
| 분야 | 항목 |
|---|---|
| Spring Boot 4 · 설정 | TS-001 ~ TS-006 |
| MyBatis · PostgreSQL | TS-010 ~ TS-016 |
| Spring Security · 인증 · CSRF | TS-020 ~ TS-027 |
| 트랜잭션 · 업무 로직 | TS-030 ~ TS-031 |
| 테스트 작성 | TS-032 ~ TS-041 |
| 화면 · Thymeleaf · JS | TS-050 ~ TS-052 |
| Redis | TS-060 ~ TS-062 |
| 개발 환경 · 운영 | TS-070 ~ TS-073 |

---

## Spring Boot 4 · 설정

### TS-001 설정 키를 바꿨는데 효과가 없다 (오류도 없음)
- **증상**: `server.servlet.encoding.*` 로 설정했는데 JSON 응답에 `charset=UTF-8` 이 없고, API 오류의 한글이 브라우저에서 깨짐
- **원인**: Spring Boot 4 에서 키가 `spring.servlet.encoding.*` 로 이동. **잘못된 키는 기동 오류 없이 무시**된다
- **해결**: 새 키 사용. 중요한 설정은 "효과"를 확인하는 테스트로 고정
- **재발 방지**: `MiraeApplicationTests#jsonResponseDeclaresUtf8Charset`
- **출처**: T00-03

### TS-002 의존성을 넣었는데 자동 설정이 동작하지 않는다
- **증상**: `flyway-core` 를 넣었는데 마이그레이션이 실행되지 않음 (오류 없음)
- **원인**: Boot 4 는 자동 설정이 기술별 모듈로 분리 — `spring-boot-starter-flyway` 가 있어야 동작
- **해결**: 해당 기술의 `spring-boot-starter-*` 를 쓴다 (Redis: `spring-boot-starter-data-redis`, 테스트 슬라이스도 `*-test` 스타터)
- **출처**: T00-04, T00-05

### TS-003 테스트 어노테이션·클래스를 찾을 수 없다 (컴파일 오류)
- **원인**: Boot 4 에서 패키지 이동. `@AutoConfigureMockMvc`·`@WebMvcTest` → `org.springframework.boot.webmvc.test.autoconfigure`, `@AutoConfigureTestDatabase` → `org.springframework.boot.jdbc.test.autoconfigure`, `ErrorController` → `org.springframework.boot.webmvc.error`, `@MockBean` 대신 `@MockitoBean`
- **해결**: 기존 테스트의 import 를 본보기로 쓴다
- **출처**: T00-02, T00-03

### TS-004 JSON 라이브러리가 두 벌 / Jackson 클래스를 못 찾음
- **원인**: Boot 4 는 **Jackson 3 (`tools.jackson.*`)**. Jackson 2(`com.fasterxml.jackson`)에 묶인 라이브러리를 넣으면 두 세대가 섞인다
- **해결**: 의존성 선택 시 Jackson 세대 확인 (jjwt 대신 `spring-security-oauth2-jose` 를 택한 이유). 테스트에서 JSON 값 추출은 `com.jayway.jsonpath.JsonPath`
- **출처**: T01-02, T02-02

### TS-005 `mirae.env` 의 한글 값이 깨진다
- **원인**: Spring 은 `.properties` 를 ISO-8859-1 로 읽음
- **해결**: `spring.config.import: optional:file:${user.home}/.mirae/mirae.env[.properties][encoding=utf-8]` — 인코딩 힌트 필수
- **재발 방지**: `EnvFileEncodingTest`
- **출처**: T01-07

### TS-006 빈 생성 실패: `No default constructor found` / `NoSuchMethodException: …<init>()`
- **증상**: `@SpringBootTest` 가 전부 `Failed to load ApplicationContext` (수십 건 동시 실패), 원인 체인에 위 메시지
- **원인**: `@Component` 클래스에 **생성자가 2개 이상**(예: 운영용 + 테스트용) → Spring 이 쓸 생성자를 고르지 못함
- **해결**: 운영용 생성자에 `@Autowired`. 테스트용은 package-private 으로
- **진단 요령**: 대량 실패 시 `build/test-results/test/TEST-*.xml` 에서 `Caused by:` 를 정렬해 맨 안쪽 원인 하나를 찾는다
- **출처**: T02-02 (`TemporaryPasswordGenerator`)

---

## MyBatis · PostgreSQL

### TS-010 Mapper XML 을 못 찾는다 / 일부만 로드된다
- **원인**: `mapper-locations: classpath:` 는 첫 클래스패스 위치만 검색 — 테스트 리소스에 같은 폴더가 생기면 main XML 을 조용히 놓침
- **해결**: `classpath*:mapper/**/*.xml` (CLAUDE.md 5.3)
- **출처**: T01-01

### TS-011 `current transaction is aborted, commands ignored until end of transaction block` (SQLSTATE 25P02)
- **원인**: PostgreSQL 은 트랜잭션 안에서 SQL 하나가 실패하면 이후 SQL 을 모두 거부
- **해결**: 롤백 기반 DB 테스트에서 "실패를 기대하는 SQL" 은 테스트당 하나. 업무 코드에서 실패할 수 있는 부가 작업(기록 등)은 별도 트랜잭션(`REQUIRES_NEW`)으로 → TS-030
- **출처**: T01-01, T01-08

### TS-012 `<if test="cond.role != null">` 이 기대대로 동작하지 않음 (record 파라미터)
- **원인**: record 에는 getter(`getRole()`)가 없어 OGNL 속성 접근이 보장되지 않음
- **해결**: test 식에서는 **접근자 메서드 호출** `cond.role() != null`, `sort.column().name() == 'LOGIN_ID'`. `#{cond.role}` 바인딩은 그대로 동작
- **출처**: T02-01

### TS-013 `#{page.offset}` 처럼 record 의 계산 메서드를 바인딩
- **원인**: record 컴포넌트가 아닌 메서드는 속성으로 인식되지 않을 수 있음
- **해결**: Mapper 메서드 인자로 `@Param("limit") int`, `@Param("offset") long` 을 따로 넘긴다
- **출처**: T02-01

### TS-014 `@MybatisTest` 가 H2 로 바꾸려 하거나 DB 연결 실패
- **해결**: `@AutoConfigureTestDatabase(replace = NONE)` + `@UseEmbeddedPostgres` (본보기: `support/db/MybatisMapperTest`)
- **출처**: T00-04

### TS-015 앱 계정에 새 테이블 권한이 없다
- **원인**: `ALTER DEFAULT PRIVILEGES` 는 **그 문장을 실행한 계정이 이후 만드는 객체**에만 적용
- **해결**: 마이그레이션은 V1 과 같은 소유 계정(`mirae_owner`, Flyway)으로 실행. 로그 테이블은 `REVOKE UPDATE, DELETE`
- **출처**: T00-04, T01-01

### TS-016 `@AfterEach` 에서 DROP/정리하다가 멈춘다 (잠금 대기)
- **원인**: JUnit 의 `@AfterEach` 가 Spring 테스트 트랜잭션 롤백보다 **먼저** 실행 → 다른 커넥션이 잠금 대기
- **해결**: 테이블 수준 정리는 `@AfterAll`, 행 데이터는 트랜잭션 롤백에 맡긴다
- **출처**: T00-04

---

## Spring Security · 인증 · CSRF

### TS-020 화면에서 입력 실수를 했는데 로그인 화면으로 튕긴다
- **원인**: `api.js` 는 401 을 "로그인 필요"로 보고 `/login` 으로 이동
- **해결**: 401 은 인증 실패에만. 업무 검증 실패(현재 비밀번호 틀림 등)는 400 (`CURRENT_PASSWORD_MISMATCH`)
- **출처**: T01-06

### TS-021 MockMvc 테스트는 통과하는데 실제 브라우저에서 CSRF 403
- **원인**: MockMvc 의 `csrf()` 도우미는 CSRF 저장소를 테스트용으로 **바꿔 끼워** 실제 쿠키(`XSRF-TOKEN`) 동작을 거치지 않음
- **해결**: 실제 서버 테스트 — `@SpringBootTest(RANDOM_PORT)` + JDK HttpClient + CookieManager 로 "화면 열기 → meta 토큰 → JS 조회 → 변경 요청" 을 재현
- **재발 방지**: `CsrfRealServerIntegrationTest` (화면 기능마다 흐름 추가 — 10 문서 4장 체크리스트)
- **출처**: T01-04, T01-04-fix1

### TS-022 로그인 후 변경 요청(비밀번호 변경·로그아웃 등)이 전부 403 "권한 없음"
- **증상**: 화면을 연 직후 바로 보내면 성공, 화면의 JS 가 조회 요청을 한 번 한 뒤 보내면 403 `ACCESS_DENIED`. 조회 응답에 `Set-Cookie: XSRF-TOKEN=; Expires=1970…`
- **원인**: 서버 세션 없는(STATELESS) 구성에서 Spring Security 기본 CSRF 인증 전략이 **매 요청을 "새 로그인"으로 보고 토큰 교체** → 화면에 넣어 둔 토큰이 낡음
- **해결**: `csrf.sessionAuthenticationStrategy(new NullAuthenticatedSessionStrategy())`, 토큰 고정 방어용 교체는 로그인 성공 시에만 (`AuthApiController` 에서 `csrfTokenRepository.saveToken(null, …)`)
- **재발 방지**: `CsrfRealServerIntegrationTest#authenticatedRequestsKeepCsrfToken` 외 3건 · 10 문서 7장 불변 규칙
- **출처**: T01-04-fix1 (사용자 신고)

### TS-023 응답에 넣은 쿠키 하나가 사라진다
- **증상**: 서블릿 응답에 쓴 `Set-Cookie`(예: CSRF 삭제)가 실제 응답에 없음
- **원인**: `ResponseEntity.headers(...)` 로 `Set-Cookie` 를 넣으면 이미 서블릿 응답에 있던 같은 이름 헤더를 **덮어씀**
- **해결**: 쿠키가 여러 곳에서 써지는 응답은 모두 `httpResponse.addHeader(SET_COOKIE, …)` 로 직접 추가
- **출처**: T01-04-fix1

### TS-024 오류 페이지 대신 빈 401 / 미인증 사용자의 404 가 401 로 나온다
- **원인**: Spring Security 가 ERROR dispatch(`/error`)에도 인증을 요구
- **해결**: `dispatcherTypeMatchers(ERROR, FORWARD).permitAll()` + `/error` permitAll, 401/403 은 `SecurityErrorHandler` 가 ProblemDetail 로
- **출처**: T00-03 → T01-04

### TS-025 `SecurityFilterChain` 을 정의했더니 기본 로그인·인증이 통째로 바뀜
- **원인**: 사용자 정의 체인이 있으면 Boot 기본 체인이 빠진다
- **해결**: 필요한 설정(인증·헤더·CSRF·예외 처리)을 모두 직접 선언하고, 바뀌지 않아야 할 동작은 테스트로 고정 (`SecurityHeadersTest`, `SecurityRulesIntegrationTest`)
- **출처**: T00-06

### TS-026 로그아웃 처리에서 누가 로그아웃하는지 모른다
- **원인**: 인증 필터가 `LogoutFilter` 보다 뒤에 있으면 로그아웃 시점에 인증 정보가 없음
- **해결**: `addFilterBefore(jwtFilter, LogoutFilter.class)`, 비밀번호 변경 강제 필터는 그 다음
- **출처**: T01-05

### TS-027 역할을 바꿨는데 그 사용자가 계속 이전 권한으로 동작
- **원인**: 역할·이름·변경 필요 여부는 Access Token 에 들어 있어 토큰 만료(15분)까지 유지됨
- **해결**: 토큰에 담긴 값을 바꾸면 대상 세션 종료(`SessionStore.deleteAllForUser`) 또는 새 토큰 발급
- **출처**: T01-06, T02-02

---

## 트랜잭션 · 업무 로직

### TS-030 실패 횟수·실패 기록이 저장되지 않는다
- **원인**: `@Transactional` 은 RuntimeException 에 롤백 → "기록하고 예외를 던지는" 로직의 기록이 사라짐. **Mock 단위 테스트로는 절대 드러나지 않음**
- **해결**: `@Transactional(noRollbackFor = BusinessException.class)` 또는 기록을 `REQUIRES_NEW` 로 분리 (`LoginHistoryRecorder`). DB 통합 테스트로 확인
- **출처**: T01-03, T01-08

### TS-031 Mock 테스트에서 생성된 ID 가 null (NullPointerException)
- **원인**: Mock Mapper 는 MyBatis 처럼 `useGeneratedKeys` ID 를 채우지 않음
- **해결**: `willAnswer(inv -> { inv.<XxxParam>getArgument(0).setXxxId(9L); return 1; }).given(mapper).insert(any())`
- **출처**: T02-02

---

## 테스트 작성

### TS-032 테스트를 정말 돌렸는지 / 테스트가 정말 검증하는지 모르겠다
- **해결**: 핵심 규칙을 일부러 고장 내 실패를 확인하고 원복. `testRecord` HTML 로 실제 실행 결과를 남김
- **주의**: `testRecord` 직전 실행은 **전체 `clean build`** 여야 한다 (부분 실행 결과를 기록했다가 정정한 적 있음)
- **출처**: T00-04, T01-04

### TS-033 Mapper·통합 테스트가 다른 테스트의 데이터 때문에 결과가 달라진다
- **원인**: embedded PostgreSQL 은 테스트 클래스 간 **공유**. `@SpringBootTest` 통합 테스트는 데이터를 커밋한다 (앱 계정은 로그 테이블을 지울 수도 없음)
- **해결**: 고유 접두어(UUID 일부) 아이디로 만들고 그 접두어로만 조회. "전체 건수"·"마지막 관리자" 처럼 전역 상태에 의존하는 규칙은 단위 테스트로 검증
- **출처**: T02-01, T02-02

### TS-034 등록 일시 정렬 테스트가 우연히 통과/실패
- **원인**: 한 트랜잭션 안의 PostgreSQL `now()` 는 같은 값
- **해결**: 테스트에서 `created_at` 을 직접 지정 (`UPDATE … SET created_at = ?`)
- **출처**: T02-01

### TS-035 테스트 후 Redis 15번 DB 에 키가 남는다
- **원인**: 로그인·로그아웃이 만드는 부수 키(`auth:user-sessions:{id}`, `auth:blacklist:{jti}`, `auth:login-rate:{ip}`)를 정리 목록에 넣지 않음, 고정 사용자 ID 사용
- **해결**: 로그인 성공 시 세션 키 자동 등록, 로그아웃 테스트는 블랙리스트 키 등록, 사용자 ID 는 고유하게. 빌드 후 `redis-cli -n 15 --scan` 으로 0개 확인. 남았으면 **키 이름을 지정해** 삭제 (`FLUSHDB` 금지)
- **출처**: T01-05, T01-06, T01-08

### TS-036 로그인 통합 테스트가 갑자기 401 (요청 한도)
- **원인**: IP 당 분당 20회 제한 + 1초 지연
- **해결**: `mirae.auth.rate-limit-delay=0s`, 요청마다 다른 `remoteAddr` (`r.setRemoteAddr("xx-" + UUID)`)
- **출처**: T01-03

### TS-037 "만료된 토큰" 상황을 15분 기다리지 않고 재현
- **해결**: 같은 `JwtProperties` + 과거 고정 `Clock` 으로 `new JwtProvider(...)` 를 만들어 발급
- **출처**: T01-05

### TS-038 테스트 실행이 수십 분 걸린다
- **원인**: 빌드 중 맥이 잠듦 (`pmset -g log` 로 확인)
- **해결**: `caffeinate -i ./gradlew clean build`
- **출처**: T01-04

### TS-039 Redis 가 꺼져 있을 때 health 테스트가 "expected 200 but was 503" 으로만 실패
- **해결**: 같은 빌드의 `RedisIntegrationTest` 실패 메시지(해결 방법 안내)를 본다 → `brew services start redis`
- **출처**: T00-05

### TS-040 테스트 단언이 너무 넓어 엉뚱한 필드에 걸림
- **예**: "응답에 password 필드 없음" 검사가 `mustChangePassword` 에 걸림
- **해결**: 검사 의도에 맞게 좁힌다 (`hash` 포함 필드 없음). 실패 시 먼저 "제품 결함 vs 테스트 오류" 구분
- **출처**: T02-01, T00-06(화면 본문 문구 오탐)

### TS-041 렌더링 HTML 비교 테스트가 속성 순서 때문에 실패
- **원인**: Thymeleaf 출력의 속성 순서가 템플릿 작성 순서와 다를 수 있음
- **해결**: 전방탐색 정규식으로 순서 무관하게 — `<a(?=[^>]*is-active)(?=[^>]*aria-current="page")[^>]*href="/admin/users"`
- **출처**: T02-03

---

## 화면 · Thymeleaf · JS

### TS-050 Thymeleaf 주석이 브라우저 소스에 보인다 / 주석이 일찍 닫힌다
- **해결**: 내부 메모는 파서 주석 `<!--/* … */-->`. 본문에 `*/-->` 문자열을 쓰지 않는다
- **출처**: T00-03

### TS-051 인라인 스크립트·스타일·`onclick` 을 썼더니 빌드 실패
- **원인**: CSP(`script-src/style-src 'self'`) 규칙을 `TemplateSecurityRulesTest` 가 검사
- **해결**: 동작은 `static/js/{도메인}/*.js` 에서 `addEventListener`, 스타일은 `app.css` 클래스, DOM 은 `textContent`/`createElement`
- **출처**: T00-06

### TS-052 화면 컨트롤러에서 BusinessException 이 나면 500 페이지
- **원인**: 화면 요청의 미처리 예외는 컨테이너가 500 으로 처리 (`GlobalExceptionHandler` 는 API 용)
- **현황**: 화면은 골격만 그리고 데이터는 API 로 조회하는 구조라 영향 없음. 화면에서 업무 예외가 필요해지면 화면용 처리 추가
- **출처**: T00-03

---

## Redis

### TS-060 카운터에 TTL 이 안 붙어 영구히 남는다
- **원인**: `INCR` → `EXPIRE` 순서면 사이에 장애 시 TTL 누락
- **해결**: `SET key 0 NX EX ttl` 후 `INCR` (TTL 유지)
- **출처**: T01-03

### TS-061 같은 Refresh Token 으로 두 요청이 모두 재발급에 성공
- **원인**: 비교 → 교체 사이 경쟁
- **해결**: Lua 스크립트로 원자 처리, 회전 직후 10초 유예 (`RedisSessionStore` ROTATE)
- **출처**: T01-05

### TS-062 Redis 값이 이상한 바이트로 저장된다
- **원인**: 기본 `RedisTemplate` 은 Java 직렬화
- **해결**: 문자열 직렬화 `redisTemplate` 빈 정의(같은 이름이면 기본 빈 교체) — `RedisConfig`
- **출처**: T00-05

---

## 개발 환경 · 운영

### TS-070 서버를 다시 띄우려는데 DB 포트가 사용 중
- **원인**: IntelliJ Stop 연타·`kill -9` 로 embedded PostgreSQL 프로세스가 남음
- **해결**: 기동 로그가 안내하는 PID 확인 후 종료. 앞으로는 Stop 한 번만
- **출처**: T00-04

### TS-071 AI 가 서버를 직접 띄워 확인하려 함
- **규칙**: AI 는 `bootRun` 등으로 서버를 띄우지 않는다 (CLAUDE.md 규칙 5). 검증은 자동 테스트(필요하면 RANDOM_PORT 실제 서버 테스트), 사람 확인은 IntelliJ `MiraeApplication` 실행 안내

### TS-072 커밋에 비밀 값이 섞일 위험
- **해결**: 커밋 전 `git diff --cached` 에서 `~/.mirae/mirae.env` 의 JWT 시크릿·Redis 비밀번호·개발 비밀번호가 0건인지 확인 (SKILL.md 7단계)

### TS-073 개발·테스트 DB 정렬 로케일이 운영과 다를 수 있다
- **현황**: embedded DB 는 실행 환경 로케일(`C.UTF-8`), 운영 Homebrew 는 `--locale=C`. 한글 정렬이 중요한 화면에서 로케일 명시 검토
- **출처**: T00-04

---

## 항목 추가 형식

```markdown
### TS-0XX 한 줄 증상 (오류 메시지 핵심 단어 포함)
- **증상**: 무엇이 어떻게 보였나 (메시지 원문 일부)
- **원인**: 확인된 원인 (추측 금지 — 재현·로그로 확인한 것만)
- **해결**: 적용한 해결 (파일·설정 이름)
- **재발 방지**: 이를 잡는 테스트·규칙 (없으면 생략)
- **출처**: TaskID
```
- 번호는 분야 구간 안에서 다음 번호. 분야가 없으면 새 구간을 목차에 추가
- 작업 기록(`docs/tasks/`)의 `failures` 와 겹쳐도 된다 — 작업 기록은 이력, 이 문서는 검색용
