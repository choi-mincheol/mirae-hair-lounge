package com.hairlounge.mirae.global.security;

import com.hairlounge.mirae.domain.auth.service.AuthCookieWriter;
import com.hairlounge.mirae.domain.auth.service.SessionStore;
import com.hairlounge.mirae.domain.user.domain.UserRole;
import com.hairlounge.mirae.global.security.jwt.AccessTokenClaims;
import com.hairlounge.mirae.global.security.jwt.JwtProvider;
import com.hairlounge.mirae.global.security.jwt.TokenValidationException;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.RedisConnectionFailureException;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;

import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;

/**
 * {@link JwtAuthenticationFilter} 단위 테스트. (T01-04 — 토큰·세션 상태별 인증 여부, 장애 시 안전한 쪽으로 실패)
 */
class JwtAuthenticationFilterTest {

    private static final Instant EXP = Instant.parse("2026-12-01T01:15:00Z");

    private final JwtProvider jwtProvider = mock(JwtProvider.class);
    private final SessionStore sessionStore = mock(SessionStore.class);
    private final JwtAuthenticationFilter filter = new JwtAuthenticationFilter(jwtProvider, sessionStore);

    @AfterEach
    void clearContext() {
        SecurityContextHolder.clearContext();
    }

    @Test
    @DisplayName("유효한 토큰 + 살아 있는 세션이면 LoginUser 로 인증하고 역할 권한(ROLE_ADMIN)을 준다")
    void authenticatesValidTokenWithSession() throws Exception {
        given(jwtProvider.parse("good")).willReturn(claims());
        given(sessionStore.exists("sid-1")).willReturn(true);

        MockFilterChain chain = run(withToken("good"));

        assertThat(chain.getRequest()).as("다음 필터로 넘어감").isNotNull();
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        assertThat(auth).isNotNull();
        assertThat(auth.isAuthenticated()).isTrue();
        assertThat(auth.getPrincipal()).isInstanceOf(LoginUser.class);
        LoginUser user = (LoginUser) auth.getPrincipal();
        assertThat(user.userId()).isEqualTo(7L);
        assertThat(user.getName()).isEqualTo("최대표");
        assertThat(user.sessionId()).isEqualTo("sid-1");
        assertThat(auth.getAuthorities()).extracting("authority").containsExactly("ROLE_ADMIN");
    }

    @Test
    @DisplayName("쿠키가 없으면 아무것도 하지 않고 다음 단계로 넘긴다 (로그인 안 한 요청)")
    void noCookiePassesThrough() throws Exception {
        MockFilterChain chain = run(new MockHttpServletRequest());

        assertThat(chain.getRequest()).as("다음 필터로 넘어감").isNotNull();
        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
        verifyNoInteractions(jwtProvider, sessionStore);
    }

    @Test
    @DisplayName("위조·형식 오류 토큰은 인증하지 않는다 (요청은 계속 — 보호된 주소면 이후 401)")
    void invalidTokenIsNotAuthenticated() throws Exception {
        given(jwtProvider.parse("bad")).willThrow(new TokenValidationException(TokenValidationException.Reason.INVALID, "x"));

        MockFilterChain chain = run(withToken("bad"));

        assertThat(chain.getRequest()).isNotNull();
        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
    }

    @Test
    @DisplayName("만료된 토큰은 인증하지 않는다 (재발급은 T01-05)")
    void expiredTokenIsNotAuthenticated() throws Exception {
        given(jwtProvider.parse("old")).willThrow(new TokenValidationException(TokenValidationException.Reason.EXPIRED, "x"));

        run(withToken("old"));

        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
    }

    @Test
    @DisplayName("토큰은 유효해도 Redis 세션이 없으면(로그아웃·유휴 만료·강제 종료) 인증하지 않는다")
    void tokenWithoutSessionIsNotAuthenticated() throws Exception {
        given(jwtProvider.parse("good")).willReturn(claims());
        given(sessionStore.exists("sid-1")).willReturn(false);

        run(withToken("good"));

        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
    }

    @Test
    @DisplayName("Redis 장애로 세션을 확인할 수 없으면 인증하지 않는다 (안전한 쪽으로 실패, 요청 처리는 계속)")
    void redisFailureFailsClosed() throws Exception {
        given(jwtProvider.parse("good")).willReturn(claims());
        given(sessionStore.exists("sid-1")).willThrow(new RedisConnectionFailureException("down"));

        MockFilterChain chain = run(withToken("good"));

        assertThat(chain.getRequest()).isNotNull();
        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
    }

    private MockFilterChain run(MockHttpServletRequest request) throws Exception {
        MockFilterChain chain = new MockFilterChain();
        filter.doFilter(request, new MockHttpServletResponse(), chain);
        return chain;
    }

    private static MockHttpServletRequest withToken(String token) {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setCookies(new Cookie(AuthCookieWriter.ACCESS_TOKEN_COOKIE, token));
        return request;
    }

    private static AccessTokenClaims claims() {
        return new AccessTokenClaims(7L, UserRole.ADMIN, "sid-1", "최대표", "jti-1", EXP.minusSeconds(900), EXP);
    }
}
