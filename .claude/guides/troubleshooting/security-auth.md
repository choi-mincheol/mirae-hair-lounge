# 문제 해결 — Spring Security · 인증 · CSRF

> 실패하면 원인을 추측하기 전에 먼저 검색한다. 새 함정은 원인을 확인한 뒤 같은 커밋에서 이 파일에 추가한다 (형식: [README.md](README.md)).
> 관련 지침: [../03-common-parts.md](../03-common-parts.md) · [../01-invariants.md](../01-invariants.md) · [../04-testing.md](../04-testing.md)

### TS-020 화면에서 입력 실수를 했는데 로그인 화면으로 튕긴다
- **원인**: `api.js` 는 401 을 "로그인 필요"로 보고 `/login` 으로 이동
- **해결**: 401 은 인증 실패에만. 업무 검증 실패(현재 비밀번호 틀림 등)는 400 (`CURRENT_PASSWORD_MISMATCH`)
- **출처**: T01-06

### TS-021 MockMvc 테스트는 통과하는데 실제 브라우저에서 CSRF 403
- **원인**: MockMvc 의 `csrf()` 도우미는 CSRF 저장소를 테스트용으로 **바꿔 끼워** 실제 쿠키(`XSRF-TOKEN`) 동작을 거치지 않음
- **해결**: 실제 서버 테스트 — `@SpringBootTest(RANDOM_PORT)` + JDK HttpClient + CookieManager 로 "화면 열기 → meta 토큰 → JS 조회 → 변경 요청" 을 재현
- **재발 방지**: `CsrfRealServerIntegrationTest` (화면 기능마다 흐름 추가 — `.claude/guides/recipes/new-menu.md` 완료 체크리스트)
- **출처**: T01-04, T01-04-fix1

### TS-022 로그인 후 변경 요청(비밀번호 변경·로그아웃 등)이 전부 403 "권한 없음"
- **증상**: 화면을 연 직후 바로 보내면 성공, 화면의 JS 가 조회 요청을 한 번 한 뒤 보내면 403 `ACCESS_DENIED`. 조회 응답에 `Set-Cookie: XSRF-TOKEN=; Expires=1970…`
- **원인**: 서버 세션 없는(STATELESS) 구성에서 Spring Security 기본 CSRF 인증 전략이 **매 요청을 "새 로그인"으로 보고 토큰 교체** → 화면에 넣어 둔 토큰이 낡음
- **해결**: `csrf.sessionAuthenticationStrategy(new NullAuthenticatedSessionStrategy())`, 토큰 고정 방어용 교체는 로그인 성공 시에만 (`AuthApiController` 에서 `csrfTokenRepository.saveToken(null, …)`)
- **재발 방지**: `CsrfRealServerIntegrationTest#authenticatedRequestsKeepCsrfToken` 외 3건 · `.claude/guides/01-invariants.md`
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
