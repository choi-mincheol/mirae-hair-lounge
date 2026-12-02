package com.hairlounge.mirae.global.security;

import com.hairlounge.mirae.domain.auth.service.AuthCookieWriter;
import com.hairlounge.mirae.domain.auth.service.AuthOutcome;
import com.hairlounge.mirae.domain.auth.service.AuthSessionService;
import com.hairlounge.mirae.domain.auth.service.ClientInfo;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpHeaders;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.context.SecurityContextHolderStrategy;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

/**
 * JWT 쿠키 인증 필터 — 매 요청 인증 쿠키를 확인해 로그인 사용자를 설정한다. (T01-04, T01-05 — 설계: docs/02-architecture.md 4.4)
 *
 * <p>판단은 {@link AuthSessionService#authenticate} 가 하고, 이 필터는 결과를 요청·응답에 반영만 한다.</p>
 * <ul>
 *   <li>인증 성공 → 로그인 사용자({@link LoginUser}) 설정</li>
 *   <li>Access Token 만료 → Refresh Token 으로 재발급되면 <b>새 쿠키를 응답에 실어</b> 사용자 모르게 계속 이용 (T01-05)</li>
 *   <li>Refresh Token 무효·탈취 의심·세션 만료 → 인증 쿠키 삭제 (보호된 주소면 이후 401 / 로그인 화면)</li>
 *   <li>쿠키가 하나도 없으면 아무것도 하지 않음</li>
 * </ul>
 *
 * <p><b>안전한 쪽으로 실패 (fail-closed)</b>: Redis 장애로 세션을 확인할 수 없으면 인증하지 않는다. (docs/09-redis-guide.md 4.6)</p>
 *
 * <p>로그아웃(POST /logout)에서 누가 로그아웃하는지 알 수 있도록 LogoutFilter 보다 앞에 둔다. (SecurityConfig)
 * 빈으로 등록하지 않는다 (서블릿 필터로 두 번 실행되는 일 방지). 토큰 원문은 로그에 남기지 않는다.</p>
 */
public class JwtAuthenticationFilter extends OncePerRequestFilter {

    private static final Logger log = LoggerFactory.getLogger(JwtAuthenticationFilter.class);

    private final AuthSessionService authSessionService;
    private final AuthCookieWriter cookieWriter;
    private final SecurityContextHolderStrategy contextHolder = SecurityContextHolder.getContextHolderStrategy();

    public JwtAuthenticationFilter(AuthSessionService authSessionService, AuthCookieWriter cookieWriter) {
        this.authSessionService = authSessionService;
        this.cookieWriter = cookieWriter;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String accessToken = cookieValue(request, AuthCookieWriter.ACCESS_TOKEN_COOKIE);
        String refreshToken = cookieValue(request, AuthCookieWriter.REFRESH_TOKEN_COOKIE);
        if ((accessToken != null || refreshToken != null) && contextHolder.getContext().getAuthentication() == null) {
            apply(authenticate(accessToken, refreshToken, ClientInfo.from(request)), response);
        }
        chain.doFilter(request, response);
    }

    private AuthOutcome authenticate(String accessToken, String refreshToken, ClientInfo client) {
        try {
            return authSessionService.authenticate(accessToken, refreshToken, client);
        } catch (DataAccessException e) {
            log.warn("Redis 에 연결할 수 없어 로그인 세션을 확인하지 못했습니다. 요청을 인증하지 않습니다. (원인: {})",
                    e.getClass().getSimpleName());
            return AuthOutcome.anonymous();
        }
    }

    /** 인증 결과를 보안 컨텍스트와 응답 쿠키에 반영한다 */
    private void apply(AuthOutcome outcome, HttpServletResponse response) {
        if (outcome.user() != null) {
            SecurityContext context = contextHolder.createEmptyContext();
            context.setAuthentication(UsernamePasswordAuthenticationToken.authenticated(
                    outcome.user(), null, outcome.user().authorities()));
            contextHolder.setContext(context);
        }
        if (outcome.newAccessToken() != null) {
            cookieWriter.refreshedCookies(outcome.newAccessToken(), outcome.newRefreshToken())
                    .forEach(cookie -> response.addHeader(HttpHeaders.SET_COOKIE, cookie));
        } else if (outcome.clearCookies()) {
            cookieWriter.clearCookies().forEach(cookie -> response.addHeader(HttpHeaders.SET_COOKIE, cookie));
        }
    }

    static String cookieValue(HttpServletRequest request, String name) {
        Cookie[] cookies = request.getCookies();
        if (cookies == null) {
            return null;
        }
        for (Cookie cookie : cookies) {
            if (name.equals(cookie.getName()) && cookie.getValue() != null && !cookie.getValue().isBlank()) {
                return cookie.getValue();
            }
        }
        return null;
    }
}
