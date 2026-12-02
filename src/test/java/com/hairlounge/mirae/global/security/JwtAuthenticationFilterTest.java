package com.hairlounge.mirae.global.security;

import com.hairlounge.mirae.domain.auth.service.AuthCookieWriter;
import com.hairlounge.mirae.domain.auth.service.AuthOutcome;
import com.hairlounge.mirae.domain.auth.service.AuthProperties;
import com.hairlounge.mirae.domain.auth.service.AuthSessionService;
import com.hairlounge.mirae.domain.user.domain.UserRole;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.RedisConnectionFailureException;
import org.springframework.http.HttpHeaders;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;

import java.time.Duration;
import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;

/**
 * {@link JwtAuthenticationFilter} 단위 테스트. (T01-04, T01-05 — 인증 결과를 보안 컨텍스트·쿠키에 반영하는지)
 *
 * <p>인증 판단 자체(토큰·세션·회전)는 {@code AuthSessionServiceTest} 에서 검증한다.</p>
 */
class JwtAuthenticationFilterTest {

    private static final LoginUser USER = new LoginUser(7L, "최대표", UserRole.ADMIN, "sid-1", "jti-1",
            Instant.parse("2026-12-01T01:15:00Z"));

    private final AuthSessionService authSessionService = mock(AuthSessionService.class);
    private final AuthCookieWriter cookieWriter = new AuthCookieWriter(new AuthProperties(5, Duration.ofMinutes(30), 20,
            Duration.ZERO, Duration.ofMinutes(30), false, Duration.ofHours(12), 2, Duration.ofSeconds(10)));
    private final JwtAuthenticationFilter filter = new JwtAuthenticationFilter(authSessionService, cookieWriter);

    @AfterEach
    void clearContext() {
        SecurityContextHolder.clearContext();
    }

    @Test
    @DisplayName("인증 성공이면 LoginUser 와 역할 권한(ROLE_ADMIN)을 설정하고, 쿠키는 건드리지 않는다")
    void authenticated() throws Exception {
        given(authSessionService.authenticate(eq("at"), isNull(), any())).willReturn(AuthOutcome.authenticated(USER));

        Result result = run(cookies("at", null));

        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        assertThat(auth).isNotNull();
        assertThat(auth.getPrincipal()).isEqualTo(USER);
        assertThat(auth.getAuthorities()).extracting("authority").containsExactly("ROLE_ADMIN");
        assertThat(result.response.getHeaders(HttpHeaders.SET_COOKIE)).isEmpty();
        assertThat(result.chain.getRequest()).as("다음 필터로 넘어감").isNotNull();
    }

    @Test
    @DisplayName("재발급(회전)되면 인증하고 새 Access·Refresh Token 쿠키를 응답에 싣는다 (사용자 모르게 계속 이용)")
    void refreshedSetsNewCookies() throws Exception {
        given(authSessionService.authenticate(eq("expired"), eq("rt"), any())).willReturn(AuthOutcome.refreshed(USER, "new-at", "new-rt"));

        Result result = run(cookies("expired", "rt"));

        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNotNull();
        assertThat(result.response.getHeaders(HttpHeaders.SET_COOKIE))
                .anySatisfy(c -> assertThat(c).startsWith("MIRAE_AT=new-at").contains("HttpOnly"))
                .anySatisfy(c -> assertThat(c).startsWith("MIRAE_RT=new-rt").contains("HttpOnly"));
    }

    @Test
    @DisplayName("유예 시간 재발급(Refresh Token 회전 없음)이면 Access Token 쿠키만 새로 싣는다")
    void graceSetsOnlyAccessToken() throws Exception {
        given(authSessionService.authenticate(isNull(), eq("rt"), any())).willReturn(AuthOutcome.refreshed(USER, "new-at", null));

        Result result = run(cookies(null, "rt"));

        assertThat(result.response.getHeaders(HttpHeaders.SET_COOKIE))
                .hasSize(1)
                .allSatisfy(c -> assertThat(c).startsWith("MIRAE_AT=new-at"));
    }

    @Test
    @DisplayName("무효·탈취 의심이면 인증하지 않고 인증 쿠키 2개를 지운다 (Max-Age=0)")
    void clearRemovesCookies() throws Exception {
        given(authSessionService.authenticate(isNull(), eq("stolen"), any())).willReturn(AuthOutcome.clear());

        Result result = run(cookies(null, "stolen"));

        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
        assertThat(result.response.getHeaders(HttpHeaders.SET_COOKIE))
                .hasSize(2)
                .allSatisfy(c -> assertThat(c).contains("Max-Age=0"));
        assertThat(result.chain.getRequest()).isNotNull();
    }

    @Test
    @DisplayName("인증 쿠키가 하나도 없으면 아무것도 하지 않는다 (로그인 안 한 요청)")
    void noCookiesPassThrough() throws Exception {
        Result result = run(new MockHttpServletRequest());

        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
        assertThat(result.chain.getRequest()).isNotNull();
        verifyNoInteractions(authSessionService);
    }

    @Test
    @DisplayName("Redis 장애면 인증하지 않는다 (안전한 쪽으로 실패, 요청 처리는 계속)")
    void redisFailureFailsClosed() throws Exception {
        given(authSessionService.authenticate(eq("at"), isNull(), any())).willThrow(new RedisConnectionFailureException("down"));

        Result result = run(cookies("at", null));

        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
        assertThat(result.chain.getRequest()).isNotNull();
    }

    private record Result(MockHttpServletResponse response, MockFilterChain chain) {
    }

    private Result run(MockHttpServletRequest request) throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();
        MockFilterChain chain = new MockFilterChain();
        filter.doFilter(request, response, chain);
        return new Result(response, chain);
    }

    private static MockHttpServletRequest cookies(String accessToken, String refreshToken) {
        MockHttpServletRequest request = new MockHttpServletRequest();
        if (accessToken != null && refreshToken != null) {
            request.setCookies(new Cookie(AuthCookieWriter.ACCESS_TOKEN_COOKIE, accessToken),
                    new Cookie(AuthCookieWriter.REFRESH_TOKEN_COOKIE, refreshToken));
        } else if (accessToken != null) {
            request.setCookies(new Cookie(AuthCookieWriter.ACCESS_TOKEN_COOKIE, accessToken));
        } else if (refreshToken != null) {
            request.setCookies(new Cookie(AuthCookieWriter.REFRESH_TOKEN_COOKIE, refreshToken));
        }
        return request;
    }
}
