package com.hairlounge.mirae.domain.auth.api;

import com.hairlounge.mirae.domain.auth.dto.LoginRequest;
import com.hairlounge.mirae.domain.auth.dto.LoginResponse;
import com.hairlounge.mirae.domain.auth.service.AuthCookieWriter;
import com.hairlounge.mirae.domain.auth.service.AuthSessionService;
import com.hairlounge.mirae.domain.auth.service.ClientInfo;
import com.hairlounge.mirae.domain.auth.service.LoginResult;
import com.hairlounge.mirae.domain.auth.service.LoginService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import com.hairlounge.mirae.global.security.LoginUser;
import jakarta.validation.Valid;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.web.csrf.CsrfTokenRepository;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.net.URI;

/**
 * 인증(로그인 세션) API. (T01-03 — F-AUTH-01, 명세: docs/menus/M01-auth.md 3장)
 *
 * <p>로그인은 "세션 자원을 만든다"로 보고 {@code POST /api/v1/auth/sessions} 로 둔다. (URI 에 동사 금지 — CLAUDE.md 5.1)
 * 토큰 재발급(PUT)·로그아웃(DELETE) {@code /api/v1/auth/sessions/current} 는 T01-05.</p>
 */
@RestController
@RequestMapping("/api/v1/auth/sessions")
public class AuthApiController {

    /** 생성된 자원(현재 로그인 세션)의 위치 */
    static final URI CURRENT_SESSION = URI.create("/api/v1/auth/sessions/current");

    private final LoginService loginService;
    private final AuthSessionService authSessionService;
    private final AuthCookieWriter cookieWriter;
    private final CsrfTokenRepository csrfTokenRepository;

    public AuthApiController(LoginService loginService, AuthSessionService authSessionService, AuthCookieWriter cookieWriter,
                             CsrfTokenRepository csrfTokenRepository) {
        this.loginService = loginService;
        this.authSessionService = authSessionService;
        this.cookieWriter = cookieWriter;
        this.csrfTokenRepository = csrfTokenRepository;
    }

    /**
     * 로그인한다.
     *
     * <ul>
     *   <li>성공: 201 Created + {@code Location} + {@code Set-Cookie}(MIRAE_AT, MIRAE_RT — HttpOnly) + 사용자 요약</li>
     *   <li>실패: 401 {@code LOGIN_FAILED} / {@code ACCOUNT_LOCKED}, 입력 누락 400 — ProblemDetail</li>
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

        // 인증 쿠키도 서블릿 응답에 직접 추가한다 — ResponseEntity 헤더로 Set-Cookie 를 넣으면
        // 위에서 쓴 CSRF 쿠키 삭제 헤더를 덮어쓰기 때문 (실제 서버 테스트로 확인)
        cookieWriter.loginCookies(result.accessToken(), result.refreshToken())
                .forEach(cookie -> httpResponse.addHeader(HttpHeaders.SET_COOKIE, cookie));
        return ResponseEntity.created(CURRENT_SESSION).body(result.response());
    }

    /**
     * 토큰 재발급 확인. (T01-05 — F-AUTH-03)
     *
     * <p>실제 재발급(Refresh Token 회전)은 인증 필터가 모든 요청에서 자동으로 한다. 이 API 는 화면 JS 가 "로그인이 아직 유효한지"
     * 확인·연장하고 싶을 때 부르는 용도다: 인증 필터를 통과했다면(필요 시 새 쿠키 발급됨) 204, 재발급할 수 없으면 401.</p>
     */
    @PutMapping("/current")
    public ResponseEntity<Void> refresh() {
        return ResponseEntity.noContent().build();
    }

    /**
     * 로그아웃한다. (T01-05 — F-AUTH-04) 204 + 인증 쿠키 삭제.
     * 세션을 지워 Refresh Token 을 무효로 하고, Access Token 은 남은 시간 동안 블랙리스트에 올려 즉시 무효로 만든다.
     */
    @DeleteMapping("/current")
    public ResponseEntity<Void> logout(@AuthenticationPrincipal LoginUser loginUser, HttpServletRequest httpRequest) {
        authSessionService.logout(loginUser, ClientInfo.from(httpRequest));
        HttpHeaders headers = new HttpHeaders();
        cookieWriter.clearCookies().forEach(cookie -> headers.add(HttpHeaders.SET_COOKIE, cookie));
        return ResponseEntity.noContent().headers(headers).build();
    }
}
