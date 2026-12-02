package com.hairlounge.mirae.global.security;

import com.hairlounge.mirae.domain.user.domain.UserRole;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * {@link PasswordChangeRequiredFilter} 단위 테스트. (T01-06 — F-AUTH-06, ISMS A-6)
 */
class PasswordChangeRequiredFilterTest {

    private final PasswordChangeRequiredFilter filter = new PasswordChangeRequiredFilter(new SecurityErrorHandler());

    @AfterEach
    void clear() {
        SecurityContextHolder.clearContext();
    }

    @Test
    @DisplayName("변경 필요 사용자가 다른 API 를 호출하면 403 ProblemDetail PASSWORD_CHANGE_REQUIRED, 다음 단계로 넘기지 않음")
    void apiBlocked() throws Exception {
        login(true);
        MockHttpServletResponse response = new MockHttpServletResponse();
        MockFilterChain chain = new MockFilterChain();

        filter.doFilter(new MockHttpServletRequest("GET", "/api/v1/products"), response, chain);

        assertThat(response.getStatus()).isEqualTo(403);
        assertThat(response.getContentType()).startsWith("application/problem+json");
        assertThat(response.getContentAsString()).contains("\"code\":\"PASSWORD_CHANGE_REQUIRED\"");
        assertThat(chain.getRequest()).isNull();
    }

    @Test
    @DisplayName("변경 필요 사용자가 다른 화면을 열면 비밀번호 변경 화면으로 이동")
    void pageRedirected() throws Exception {
        login(true);
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(new MockHttpServletRequest("GET", "/dashboard"), response, new MockFilterChain());

        assertThat(response.getRedirectedUrl()).isEqualTo("/my/password");
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"/my/password", "/api/v1/users/me", "/api/v1/users/me/password", "/api/v1/auth/sessions/current",
            "/logout", "/error", "/css/app.css", "/js/user/password.js", "/favicon.svg"})
    @DisplayName("변경 필요 사용자라도 비밀번호 변경·내 정보·로그아웃·정적 파일은 허용")
    void allowedPaths(String path) throws Exception {
        login(true);
        MockFilterChain chain = new MockFilterChain();

        filter.doFilter(new MockHttpServletRequest("GET", path), new MockHttpServletResponse(), chain);

        assertThat(chain.getRequest()).isNotNull();
    }

    @Test
    @DisplayName("/my/password 와 비슷한 다른 경로(/my/password-x)는 허용 목록에 해당하지 않는다")
    void exactMatchOnly() throws Exception {
        login(true);
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(new MockHttpServletRequest("GET", "/my/password-x"), response, new MockFilterChain());

        assertThat(response.getRedirectedUrl()).isEqualTo("/my/password");
    }

    @Test
    @DisplayName("변경이 필요 없는 사용자·비로그인 요청은 그대로 통과 (비로그인은 뒤의 인가 규칙이 처리)")
    void normalUsersPass() throws Exception {
        login(false);
        MockFilterChain chain = new MockFilterChain();
        filter.doFilter(new MockHttpServletRequest("GET", "/api/v1/products"), new MockHttpServletResponse(), chain);
        assertThat(chain.getRequest()).isNotNull();

        SecurityContextHolder.clearContext();
        MockFilterChain anonymousChain = new MockFilterChain();
        filter.doFilter(new MockHttpServletRequest("GET", "/dashboard"), new MockHttpServletResponse(), anonymousChain);
        assertThat(anonymousChain.getRequest()).isNotNull();
    }

    private static void login(boolean mustChangePassword) {
        LoginUser user = new LoginUser(7L, "김직원", UserRole.USER, "sid", "jti", Instant.now().plusSeconds(600),
                mustChangePassword);
        SecurityContextHolder.getContext().setAuthentication(
                UsernamePasswordAuthenticationToken.authenticated(user, null, user.authorities()));
    }
}
