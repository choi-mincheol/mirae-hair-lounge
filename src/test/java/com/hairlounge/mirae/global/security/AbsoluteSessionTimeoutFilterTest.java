package com.hairlounge.mirae.global.security;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * {@link AbsoluteSessionTimeoutFilter} 단위 테스트. (T11-01 — 로그인 후 12시간 절대 만료, ISMS A-8)
 *
 * <p>실제 앱에서 DB 세션과 함께 동작하는지는 {@code SessionLifecycleIntegrationTest#absoluteTimeout} 에서 확인한다.</p>
 */
class AbsoluteSessionTimeoutFilterTest {

    private static final Instant NOW = Instant.parse("2026-12-16T03:00:00Z");
    private static final Duration TWELVE_HOURS = Duration.ofHours(12);

    private final AbsoluteSessionTimeoutFilter filter =
            new AbsoluteSessionTimeoutFilter(TWELVE_HOURS, Clock.fixed(NOW, ZoneOffset.UTC));

    @AfterEach
    void clear() {
        SecurityContextHolder.clearContext();
    }

    @Test
    @DisplayName("로그인 후 12시간이 되는 순간(경계 포함)부터 세션을 지우고 보안 컨텍스트를 비운다 — 요청은 계속 진행(이후 401/로그인 화면)")
    void expiredAtBoundary() throws Exception {
        MockHttpSession session = sessionCreatedAt(NOW.minus(TWELVE_HOURS));
        MockFilterChain chain = new MockFilterChain();

        filter.doFilter(request(session), new MockHttpServletResponse(), chain);

        assertThat(session.isInvalid()).isTrue();
        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
        assertThat(chain.getRequest()).as("다음 필터로 넘긴다").isNotNull();
    }

    @Test
    @DisplayName("12시간 1밀리초 전이면 그대로 둔다 (세션·로그인 유지)")
    void notYetExpired() throws Exception {
        MockHttpSession session = sessionCreatedAt(NOW.minus(TWELVE_HOURS).plusMillis(1));
        SecurityContextHolder.getContext().setAuthentication(new TestingAuthenticationToken("u", null, "ROLE_USER"));

        filter.doFilter(request(session), new MockHttpServletResponse(), new MockFilterChain());

        assertThat(session.isInvalid()).isFalse();
        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNotNull();
    }

    @Test
    @DisplayName("세션이 없는 요청(로그인 전)은 세션을 만들지 않고 그대로 통과한다")
    void noSessionPassesThrough() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/login");
        MockFilterChain chain = new MockFilterChain();

        filter.doFilter(request, new MockHttpServletResponse(), chain);

        assertThat(request.getSession(false)).isNull();
        assertThat(chain.getRequest()).isNotNull();
    }

    private static MockHttpSession sessionCreatedAt(Instant createdAt) {
        return new MockHttpSession() {
            @Override
            public long getCreationTime() {
                return createdAt.toEpochMilli();
            }
        };
    }

    private static MockHttpServletRequest request(MockHttpSession session) {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/v1/users/me");
        request.setSession(session);
        return request;
    }
}
