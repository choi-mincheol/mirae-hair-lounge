package com.hairlounge.mirae.global.security;

import com.hairlounge.mirae.domain.auth.service.AuthCookieWriter;
import com.hairlounge.mirae.domain.auth.service.SessionStore;
import com.hairlounge.mirae.global.security.jwt.AccessTokenClaims;
import com.hairlounge.mirae.global.security.jwt.JwtProvider;
import com.hairlounge.mirae.global.security.jwt.TokenValidationException;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.context.SecurityContextHolderStrategy;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

/**
 * JWT 쿠키 인증 필터 — 매 요청 Access Token 쿠키를 확인해 로그인 사용자를 설정한다. (T01-04, 설계: docs/02-architecture.md 4.4)
 *
 * <p><b>처리</b></p>
 * <ol>
 *   <li>{@code MIRAE_AT} 쿠키가 없으면 그냥 통과 (로그인 안 한 요청 — 보호된 주소면 이후 401/로그인 화면 이동)</li>
 *   <li>토큰 검증 (서명·발급자·만료, {@link JwtProvider#parse}) — 실패하면 인증하지 않고 통과</li>
 *   <li>Redis 로그인 세션 존재 확인 — 로그아웃·강제 종료·유휴 타임아웃으로 세션이 없으면 인증하지 않음</li>
 *   <li>모두 통과하면 {@link LoginUser} 로 인증 정보를 설정</li>
 * </ol>
 *
 * <p><b>안전한 쪽으로 실패 (fail-closed)</b>: Redis 장애로 세션을 확인할 수 없으면 인증하지 않는다.
 * 확인을 건너뛰면 로그아웃된 토큰도 통과되기 때문이다. (docs/09-redis-guide.md 4.6)</p>
 *
 * <p>토큰 만료 시 Refresh Token 으로 자동 재발급, 블랙리스트 확인, 유휴 시간 연장은 T01-05 에서 추가한다.</p>
 *
 * <p><b>보안:</b> 토큰 원문은 로그에 남기지 않는다. (ISMS L-4) 빈으로 등록하지 않고 SecurityConfig 에서 직접 만들어
 * 보안 필터 체인에만 넣는다 (서블릿 필터로 두 번 실행되는 일 방지).</p>
 */
public class JwtAuthenticationFilter extends OncePerRequestFilter {

    private static final Logger log = LoggerFactory.getLogger(JwtAuthenticationFilter.class);

    private final JwtProvider jwtProvider;
    private final SessionStore sessionStore;
    private final SecurityContextHolderStrategy contextHolder = SecurityContextHolder.getContextHolderStrategy();

    public JwtAuthenticationFilter(JwtProvider jwtProvider, SessionStore sessionStore) {
        this.jwtProvider = jwtProvider;
        this.sessionStore = sessionStore;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String token = cookieValue(request, AuthCookieWriter.ACCESS_TOKEN_COOKIE);
        if (token != null && contextHolder.getContext().getAuthentication() == null) {
            LoginUser loginUser = authenticate(token);
            if (loginUser != null) {
                SecurityContext context = contextHolder.createEmptyContext();
                context.setAuthentication(UsernamePasswordAuthenticationToken.authenticated(loginUser, null, loginUser.authorities()));
                contextHolder.setContext(context);
            }
        }
        chain.doFilter(request, response);
    }

    /** 토큰·세션을 확인해 로그인 사용자를 돌려준다. 인증할 수 없으면 null */
    private LoginUser authenticate(String token) {
        try {
            AccessTokenClaims claims = jwtProvider.parse(token);
            if (!sessionStore.exists(claims.sessionId())) {
                log.debug("로그인 세션 없음(로그아웃·만료): userId={}", claims.userId());
                return null;
            }
            return LoginUser.from(claims);
        } catch (TokenValidationException e) {
            log.debug("Access Token 인증 실패: reason={}", e.getReason());
            return null;
        } catch (DataAccessException e) {
            log.warn("Redis 에 연결할 수 없어 로그인 세션을 확인하지 못했습니다. 요청을 인증하지 않습니다. (원인: {})",
                    e.getClass().getSimpleName());
            return null;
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
