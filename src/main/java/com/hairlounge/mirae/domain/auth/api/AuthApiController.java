package com.hairlounge.mirae.domain.auth.api;

import com.hairlounge.mirae.domain.auth.dto.LoginRequest;
import com.hairlounge.mirae.domain.auth.dto.LoginResponse;
import com.hairlounge.mirae.domain.auth.service.LoginResult;
import com.hairlounge.mirae.domain.auth.service.LoginService;
import com.hairlounge.mirae.domain.auth.service.LoginSessionManager;
import com.hairlounge.mirae.global.security.LoginUser;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.web.csrf.CsrfTokenRepository;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.net.URI;

/**
 * 인증(로그인 세션) API. (T01-03 — F-AUTH-01·04, 명세: docs/menus/M01-auth.md 3장, T11-01 세션 로그인으로 전환)
 *
 * <p>로그인은 "세션 자원을 만든다"로 보고 {@code POST /api/v1/auth/sessions} 로 둔다. (URI 에 동사 금지 — CLAUDE.md 5.1)
 * 로그아웃은 {@code DELETE /api/v1/auth/sessions/current}. 세션은 서버(PostgreSQL)에 있고 브라우저에는 세션 ID 쿠키
 * {@code MIRAE_SID} 만 간다 — 토큰 재발급 같은 별도 절차가 없다.</p>
 */
@RestController
@RequestMapping("/api/v1/auth/sessions")
public class AuthApiController {

    /** 생성된 자원(현재 로그인 세션)의 위치 */
    static final URI CURRENT_SESSION = URI.create("/api/v1/auth/sessions/current");

    private final LoginService loginService;
    private final LoginSessionManager sessionManager;
    private final CsrfTokenRepository csrfTokenRepository;

    public AuthApiController(LoginService loginService, LoginSessionManager sessionManager,
                             CsrfTokenRepository csrfTokenRepository) {
        this.loginService = loginService;
        this.sessionManager = sessionManager;
        this.csrfTokenRepository = csrfTokenRepository;
    }

    /**
     * 로그인한다.
     *
     * <ul>
     *   <li>성공: 201 Created + {@code Location} + {@code Set-Cookie}(MIRAE_SID — HttpOnly·SameSite=Strict, <b>새 세션 ID</b>) + 사용자 요약</li>
     *   <li>실패: 401 {@code LOGIN_FAILED} / {@code ACCOUNT_LOCKED}, 입력 누락 400 — ProblemDetail (세션을 만들지 않는다)</li>
     * </ul>
     *
     * <p>접속 IP 는 {@code remoteAddr} 만 쓴다. 프록시 없는 루프백 운영이라, 위조 가능한 {@code X-Forwarded-For} 헤더는 믿지 않는다. (사용자 승인)</p>
     */
    @PostMapping
    public ResponseEntity<LoginResponse> login(@Valid @RequestBody LoginRequest request, HttpServletRequest httpRequest,
                                               HttpServletResponse httpResponse) {
        LoginResult result = loginService.login(request, httpRequest.getRemoteAddr(),
                httpRequest.getHeader(HttpHeaders.USER_AGENT));

        // 로그인 성공 시 CSRF 토큰을 버린다 (토큰 고정 공격 방어) — 다음 화면을 열 때 새 토큰이 발급된다.
        // 요청마다 교체하지 않으므로 여기서 한 번만 바꾼다 (SecurityConfig 참고, T01-04 버그 수정)
        csrfTokenRepository.saveToken(null, httpRequest, httpResponse);

        // 새 세션 시작 (이전 세션 폐기 → 새 세션 ID, 동시 로그인 한도). 세션 쿠키는 Spring Session 이 서블릿 응답에 직접 붙인다
        // — ResponseEntity 헤더로 Set-Cookie 를 넣으면 위의 CSRF 쿠키 삭제 헤더를 덮어쓰므로 쿠키는 여기서 넣지 않는다 (S-023)
        sessionManager.start(result.user(), httpRequest, httpResponse);
        return ResponseEntity.created(CURRENT_SESSION).body(result.response());
    }

    /**
     * 로그아웃한다. (F-AUTH-04) 204 — 세션을 지워 즉시 무효로 만들고, 세션 쿠키는 Spring Session 이 만료시킨다.
     */
    @DeleteMapping("/current")
    public ResponseEntity<Void> logout(@AuthenticationPrincipal LoginUser loginUser, HttpServletRequest httpRequest) {
        sessionManager.logout(loginUser, httpRequest);
        return ResponseEntity.noContent().build();
    }
}
