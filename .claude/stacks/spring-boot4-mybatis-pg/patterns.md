# 스택 공통 패턴 — Spring Boot 4 · MyBatis · PostgreSQL · Spring Security · Thymeleaf

> 이 스택에서 검증된 설계·구현 패턴 (프로젝트 무관). 프로젝트는 이 패턴을 실제 클래스로 구체화해 `project/03-common-parts.md` 에 본보기 경로와 함께 적는다.
> 함정 번호 `S-0XX` 는 [troubleshooting/](troubleshooting/README.md).

## 1. 오류 응답 (RFC 9457 ProblemDetail)
- 업무 오류는 `BusinessException(ErrorCode)` 하나로 던지고 `@RestControllerAdvice`(`ResponseEntityExceptionHandler` 상속)에서 ProblemDetail 로 변환
- 응답 필드: `type`(`/problems/{code-kebab}`)·`title`·`status`·`detail`·`instance`(쿼리스트링 제외 경로) + 확장 `code`·`timestamp`·`errors[{field, reason}]`
- 필드 오류 사유에 **입력값을 넣지 않는다** (비밀번호 등). 5xx 는 일반 문구, 원인은 서버 로그만
- 보안 필터 단계(401/403)는 진입점·거부 핸들러에서 **같은 변환기**로 같은 형식을 쓴다
- `/error`(error dispatch)는 오류 컨트롤러가 처리 — 인코딩 직접 지정 (S-001), 보안 permitAll (S-024)
- 401 은 인증 실패에만 (S-020)

## 2. 목록 API
- 공통 `PageRequest(page, size)`(범위 검증, offset), `PageResponse(content, page, size, totalElements, totalPages)`
- 정렬은 허용 목록 enum → XML `<choose>` (S-017), 검색어 LIKE 이스케이프 (S-018)
- 0건이면 목록 쿼리 생략, 같은 값 정렬 고정(pk), NULL 위치 명시
- 목록 응답은 필요한 칼럼만 담은 record 로 바로 조회 (민감 칼럼은 읽지도 않기)

## 3. 인증
사용자·서버 규모로 고른다. 서버 1대·사용자 소수면 **3.1 서버 세션**(구성요소가 적다), 서버 여러 대·외부 클라이언트가 있으면 3.2 JWT.

### 3.1 서버 세션 + DB 세션 저장소 (Spring Session JDBC)
- 세션은 이미 쓰는 DB 에 저장 — 별도 저장소(Redis)·서명 키 관리가 없다. 스키마는 라이브러리 공식 SQL 을 마이그레이션으로 만들고 자동 생성은 끈다(`initialize-schema: never`)
- 쿠키 속성은 `CookieSerializer` 빈으로 직접 (S-045): HttpOnly·SameSite=Strict·세션 쿠키(Max-Age 없음)·Secure(HTTPS 시). 읽을 때 세션 ID 형식이 아닌 값은 버린다 (S-046)
- `SessionCreationPolicy.NEVER` + 요청 캐시 끔 → **세션은 로그인 성공 때만** 만든다. 로그인 시 이전 세션 삭제 후 새 세션(세션 고정 방지), 보안 컨텍스트는 `HttpSessionSecurityContextRepository.saveContext` 로 직접 저장
- 유휴 만료 = 세션 `maxInactiveInterval`, 절대 만료 = 세션 생성 시각을 보는 필터(`LogoutFilter` 앞). 동시 세션 제한·강제 종료 = `FindByIndexNameSessionRepository.findByPrincipalName`(사용자 색인에는 바뀌지 않는 사용자 ID)
- 세션에 넣는 인증 주체는 `Serializable` record (비밀번호·해시 없음). 역할 등이 바뀌면 그 사용자 세션 삭제 (S-026), 본인 변경이면 현재 세션의 보안 컨텍스트를 새 주체로 저장
- 세션 삭제는 Spring Session 이 별도 트랜잭션으로 바로 커밋한다 → 업무 트랜잭션의 되돌릴 수 없는 작업으로 보고 감사 기록 등은 그 전에
- 로그인 요청 제한(IP 당 분당 N회)은 서버 1대면 앱 메모리(`ConcurrentHashMap.compute` 로 원자 증가, 구간 끝난 항목 정리)로 충분
- CSRF·로그아웃·필터 순서는 아래 3.2 와 같다

### 3.2 STATELESS JWT 쿠키 + Redis 세션
- Access Token(짧게) + Refresh Token(회전) 을 HttpOnly·SameSite=Strict 쿠키로. Redis 세션으로 유휴·절대 시간·동시 세션·즉시 무효화
- 매 요청: 유효 AT → 블랙리스트·세션 확인 → 세션 연장 / 만료 AT·없음 → RT 회전 재발급 / **위조 AT → 재발급 안 함**
- RT 회전·재사용 판정은 Lua 원자 처리 + 짧은 유예 (S-027). 로그아웃 = 세션 삭제 + AT 블랙리스트(남은 시간 TTL)
- 인증 주체는 record(`implements AuthenticatedPrincipal`) — 컨트롤러는 `@AuthenticationPrincipal`
- 필터 순서: 인증 필터 → `LogoutFilter` 앞 (S-025), 추가 차단 필터(예: 비밀번호 변경 강제)는 인증 필터 다음, **기본 차단 + 허용 목록**
- 토큰 클레임을 바꾸는 기능 → 세션 종료 또는 새 토큰 (S-026)
- CSRF: `CookieCsrfTokenRepository`(HttpOnly) + 화면 `<meta>` 전달 (S-029), **요청마다 교체 금지 · 로그인 성공 시에만 교체** (S-022), 여러 쿠키는 서블릿 응답에 직접 (S-023)

## 4. 트랜잭션 · 데이터
- 트랜잭션은 서비스 계층, 조회는 `readOnly = true`
- "실패를 기록하고 예외를 던지는" 로직은 `noRollbackFor` 또는 기록 `REQUIRES_NEW` (S-030)
- 동시성 불변 조건은 `FOR UPDATE` 잠금 후 판단 (S-019)
- 현재 시각은 `Clock` 빈 주입 (`OffsetDateTime.now(clock)`) — 테스트에서 고정 시계
- 금액 `BigDecimal`/`NUMERIC`, 일시 `TIMESTAMPTZ`/`OffsetDateTime`, 코드값 `VARCHAR + CHECK`(enum 이름과 같게 — enum 전부를 실제 DB 에 넣어 보는 테스트)
- 정책값은 `@ConfigurationProperties` record 생성자에서 검증 → 잘못된 값이면 기동 실패. 비밀 값은 환경변수·저장소 밖 파일 (S-005)

## 5. 화면 (Thymeleaf + Vanilla JS, CSP)
- 서버는 골격만, 데이터는 fetch 래퍼로 REST 호출 (CSRF 헤더 자동, 401 → 로그인, ProblemDetail → 알림·폼 오류)
- 인라인 스크립트·스타일·이벤트 속성·`innerHTML`·`th:utext` 금지를 정적 검사 테스트로 강제 (S-051)
- 레이아웃은 fragment 조립(`th:replace`), 모달은 `<dialog>` (S-053), 내부 메모는 파서 주석 (S-050)
- 일회성 비밀 값(임시 비밀번호 등)은 전용 대화상자 1회 표시, 닫으면 지움

## 6. 테스트 계층
| 대상 | 방식 |
|---|---|
| 서비스 | JUnit 5 + Mockito, 고정 `Clock`, 정상·예외·호출 순서(`InOrder`)·`never` |
| Mapper | `@MybatisTest` + `replace = NONE` + 실제 PostgreSQL (S-014), 공유 DB 주의 (S-033) |
| REST 컨트롤러 | `@WebMvcTest` + 실제 보안 설정 `@Import` + 인증 주체 `authentication(...)` — CSRF 실제 동작은 검증 못 함 (S-021) |
| 흐름 통합 | `@SpringBootTest` + MockMvc + 실제 DB(Redis 를 쓰면 테스트 DB 번호), 실제 로그인 API 로 쿠키 획득 |
| CSRF·쿠키 | `RANDOM_PORT` + JDK HttpClient + CookieManager — 화면 기능마다 흐름 |
| Redis 구현 (쓰는 경우) | `@DataRedisTest` + 테스트 DB 번호 + 키 정리 (S-035) |
- 테스트 유효성: 핵심 규칙을 일부러 고장 내 실패 확인 → 원복 → 전체 빌드
