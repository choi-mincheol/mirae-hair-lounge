package com.hairlounge.mirae.domain.auth.api;

import com.hairlounge.mirae.domain.auth.dto.LoginRequest;
import com.hairlounge.mirae.domain.auth.dto.LoginResponse;
import com.hairlounge.mirae.domain.auth.service.AuthCookieWriter;
import com.hairlounge.mirae.domain.auth.service.AuthSessionService;
import com.hairlounge.mirae.domain.auth.service.ClientInfo;
import com.hairlounge.mirae.domain.auth.service.LoginResult;
import com.hairlounge.mirae.domain.auth.service.LoginService;
import jakarta.servlet.http.HttpServletRequest;
import com.hairlounge.mirae.global.security.LoginUser;
import jakarta.validation.Valid;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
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

    public AuthApiController(LoginService loginService, AuthSessionService authSessionService, AuthCookieWriter cookieWriter) {
        this.loginService = loginService;
        this.authSessionService = authSessionService;
        this.cookieWriter = cookieWriter;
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
    public ResponseEntity<LoginResponse> login(@Valid @RequestBody LoginRequest request, HttpServletRequest httpRequest) {
        LoginResult result = loginService.login(request, httpRequest.getRemoteAddr(),
                httpRequest.getHeader(HttpHeaders.USER_AGENT));

        HttpHeaders headers = new HttpHeaders();
        cookieWriter.loginCookies(result.accessToken(), result.refreshToken())
                .forEach(cookie -> headers.add(HttpHeaders.SET_COOKIE, cookie));
        return ResponseEntity.created(CURRENT_SESSION).headers(headers).body(result.response());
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
