package com.hairlounge.mirae.domain.auth.web;

import com.hairlounge.mirae.domain.auth.service.AuthSessionService;
import com.hairlounge.mirae.domain.user.domain.UserRole;
import com.hairlounge.mirae.domain.auth.service.AuthCookieWriter;
import com.hairlounge.mirae.global.config.AuthConfig;
import com.hairlounge.mirae.global.config.SecurityConfig;
import com.hairlounge.mirae.global.security.LoginUser;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Instant;

import static org.hamcrest.Matchers.allOf;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.matchesPattern;
import static org.hamcrest.Matchers.not;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;

/**
 * {@link LoginPageController} — 로그인 화면 테스트. (T01-04)
 */
@WebMvcTest(LoginPageController.class)
@Import({SecurityConfig.class, AuthConfig.class, AuthCookieWriter.class})
class LoginPageControllerTest {

    @Autowired
    private MockMvc mockMvc;

    /** SecurityConfig 의 JWT 인증 필터가 쓰는 구성요소 (이 테스트에서는 쿠키 인증을 쓰지 않으므로 Mock) */
    @MockitoBean
    private AuthSessionService authSessionService;

    @Test
    @DisplayName("로그인 화면은 로그인 없이 열리고, 아이디·비밀번호 입력 칸, CSRF meta, 로그인 스크립트가 있다")
    void rendersLoginForm() throws Exception {
        mockMvc.perform(get("/login"))
                .andExpect(status().isOk())
                .andExpect(view().name("auth/login"))
                .andExpect(content().string(allOf(
                        containsString("id=\"loginId\""),
                        containsString("type=\"password\""),
                        containsString("autocomplete=\"current-password\""),
                        matchesPattern("(?s).*<meta name=\"_csrf\" content=\"[^\"]+\">.*"),
                        containsString("src=\"/js/auth/login.js\""),
                        containsString("src=\"/js/common/api.js\""),
                        not(containsString("로그아웃되었습니다")))));
    }

    @Test
    @DisplayName("로그아웃 후(?logout)에는 '로그아웃되었습니다' 안내가 보인다")
    void showsLogoutNotice() throws Exception {
        mockMvc.perform(get("/login").param("logout", ""))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("로그아웃되었습니다.")));
    }

    @Test
    @DisplayName("이미 로그인한 사용자가 로그인 화면을 열면 대시보드로 보낸다")
    void loggedInUserIsRedirected() throws Exception {
        LoginUser user = new LoginUser(1L, "최대표", UserRole.ADMIN, "sid", "jti", Instant.now().plusSeconds(600));

        mockMvc.perform(get("/login").with(authentication(
                        UsernamePasswordAuthenticationToken.authenticated(user, null, user.authorities()))))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/dashboard"));
    }
}
