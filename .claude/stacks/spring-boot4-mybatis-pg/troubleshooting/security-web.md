# 스택 함정 — Spring Security · 인증(JWT 쿠키) · CSRF · 웹

> 스택 공통 지식 (프로젝트 무관). 전제: 서버 세션 없는(STATELESS) JWT 쿠키 인증 + 서버 렌더링 화면 + fetch 래퍼. 형식: [README.md](README.md)

### S-020 화면에서 입력 실수를 했는데 로그인 화면으로 튕긴다
- **원인**: 화면 공통 fetch 래퍼가 401 을 "로그인 필요"로 보고 로그인 화면으로 이동
- **해결**: 401 은 인증 실패에만. 업무 검증 실패(예: 현재 비밀번호 틀림)는 400

### S-021 MockMvc 테스트는 통과하는데 실제 브라우저에서 CSRF 403
- **원인**: MockMvc 의 `csrf()` 도우미는 CSRF 저장소를 테스트용으로 **바꿔 끼워** 실제 쿠키 동작을 거치지 않음. MockMvc 는 error dispatch 도 하지 않음
- **해결**: 실제 서버 테스트 — `@SpringBootTest(webEnvironment = RANDOM_PORT)` + JDK `HttpClient` + `CookieManager` 로 "화면 열기 → meta 토큰 → JS 조회 → 변경 요청" 재현. 화면 기능마다 흐름 1개

### S-022 로그인 후 변경 요청이 전부 403 (화면을 연 직후엔 성공)
- **증상**: 화면의 JS 가 조회 요청을 한 번 한 뒤 보내면 403. 조회 응답에 `Set-Cookie: XSRF-TOKEN=; Expires=1970…`
- **원인**: STATELESS 구성에서 기본 CSRF 인증 전략(`CsrfAuthenticationStrategy`)이 **매 요청을 "새 로그인"으로 보고 토큰 교체** → 화면의 토큰이 낡음
- **해결**: `csrf.sessionAuthenticationStrategy(new NullAuthenticatedSessionStrategy())`, 토큰 고정 방어용 교체는 로그인 성공 시에만 (`csrfTokenRepository.saveToken(null, req, res)`)

### S-023 응답에 넣은 쿠키 하나가 사라진다
- **원인**: `ResponseEntity.headers(...)` 로 `Set-Cookie` 를 넣으면 이미 서블릿 응답에 있던 `Set-Cookie` 를 **덮어씀**
- **해결**: 쿠키가 여러 곳에서 써지는 응답은 모두 `HttpServletResponse.addHeader(SET_COOKIE, …)` 로 직접 추가

### S-024 오류 페이지 대신 빈 401 / 미인증 404 가 401 로
- **원인**: Spring Security 가 ERROR dispatch(`/error`)에도 인증 요구
- **해결**: `dispatcherTypeMatchers(ERROR, FORWARD).permitAll()` + `/error` permitAll, 401/403 은 진입점·거부 핸들러에서 ProblemDetail 로

### S-025 로그아웃 처리에서 누가 로그아웃하는지 모른다
- **원인**: 사용자 정의 인증 필터가 `LogoutFilter` 보다 뒤
- **해결**: `addFilterBefore(인증필터, LogoutFilter.class)`

### S-026 권한을 바꿨는데 그 사용자가 이전 권한으로 동작
- **원인**: 역할 등 클레임은 Access Token 에 있어 만료까지 유지
- **해결**: 토큰에 담긴 값을 바꾸면 대상 세션 종료(다시 로그인) 또는 새 토큰 발급

### S-027 같은 Refresh Token 으로 두 요청이 모두 재발급 / 다중 탭이 탈취로 오인
- **해결**: 비교·교체를 Redis Lua 로 원자 처리 + 직전 토큰 짧은 유예(예: 10초). 유예 뒤 재사용은 사용자 전체 세션 종료

### S-028 JWT 디코더 검증기를 바꿨더니 만료 검사가 빠짐
- **원인**: `NimbusJwtDecoder` 기본 검증기를 교체하면 만료 검증도 함께 빠진다
- **해결**: 만료를 직접 검사 → "만료"와 "위조"를 구분해 처리 (만료만 재발급)

### S-029 Spring Security 6+ 에서 쿠키 값을 그대로 헤더에 보냈더니 CSRF 실패
- **원인**: 요청 속성의 CSRF 토큰은 요청마다 마스킹(BREACH 방어)
- **해결**: 서버 렌더링 화면은 `_csrf` 요청 속성을 `<meta>` 로 넘기고 JS 가 그 값을 헤더(`X-XSRF-TOKEN`)로 보낸다 (쿠키는 HttpOnly 로 둬도 됨)

### S-042 권한 없는 사용자가 403 대신 400(입력 검증 오류)을 받는다 (`@PreAuthorize` 만 있는 변경 API)
- **증상**: 일반 사용자가 관리자 전용 등록 API 에 빈 본문을 보내면 403 이 아니라 400 `errors[]`(필드 검증 메시지)가 온다
- **원인**: `@Valid @RequestBody` 검증은 컨트롤러 메서드를 부르기 전 인자 해석 단계에서 실행되고, `@PreAuthorize` 는 메서드 호출 시점에 검사한다 → 검증 실패가 권한 검사보다 먼저 응답된다
- **해결**: 권한이 다른 변경 요청(POST·PUT·PATCH·DELETE)은 보안 필터의 URL 규칙(`requestMatchers(HttpMethod.X, 경로…).hasRole(…)`)으로 먼저 막고, `@PreAuthorize` 는 이중 방어로 둔다. 확인 테스트: 아직 컨트롤러가 없는 경로에 권한 없는 요청 → 403(규칙이 막음) vs 404(규칙 통과)
