package com.hairlounge.mirae.domain.user.web;

import com.hairlounge.mirae.domain.auth.service.LoginSessionManager;
import com.hairlounge.mirae.global.config.AuthConfig;
import com.hairlounge.mirae.global.config.SecurityConfig;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import static org.hamcrest.Matchers.allOf;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.matchesPattern;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;

/**
 * {@link UserAdminPageController} 테스트 — 사용자 관리 화면 골격·권한·메뉴. (T02-03)
 */
@WebMvcTest(UserAdminPageController.class)
@Import({SecurityConfig.class, AuthConfig.class})
class UserAdminPageControllerTest {

    @MockitoBean
    private LoginSessionManager loginSessionManager;

    @Autowired
    private MockMvc mockMvc;

    @Test
    @WithMockUser(roles = "ADMIN")
    @DisplayName("관리자: 200 + 검색·표·페이지·대화상자 3종 골격, 화면 스크립트 연결, 메뉴 '사용자 관리' 활성")
    void adminSeesPage() throws Exception {
        mockMvc.perform(get("/admin/users"))
                .andExpect(status().isOk())
                .andExpect(view().name("user/admin-users"))
                .andExpect(content().string(allOf(
                        containsString("<title>사용자 관리 - 미래미용마트 ERP</title>"),
                        containsString("id=\"user-search\""),
                        containsString("id=\"user-rows\""),
                        // 쪽 넘기기: 공통 조각(fragments/list :: pagination) + 공통 스크립트가 화면 스크립트보다 먼저 (T10-02)
                        containsString("id=\"page-prev\""),
                        containsString("id=\"page-info\""),
                        containsString("id=\"page-next\""),
                        containsString("aria-describedby=\"page-info\""),
                        matchesPattern("(?s).*src=\"/js/common/list-page\\.js\".*src=\"/js/user/admin-users\\.js\".*"),
                        containsString("id=\"inactive-warning\""),
                        containsString("<dialog id=\"user-create-dialog\""),
                        containsString("<dialog id=\"user-edit-dialog\""),
                        containsString("<dialog id=\"temp-password-dialog\""),
                        containsString("src=\"/js/user/admin-users.js\""),
                        containsString("<meta name=\"_csrf\""),
                        // 메뉴 링크에 활성 표시(is-active, aria-current) — 속성 순서와 관계없이 확인
                        matchesPattern("(?s).*<a(?=[^>]*is-active)(?=[^>]*aria-current=\"page\")[^>]*href=\"/admin/users\"[^>]*>\\s*사용자 관리\\s*</a>.*"))));
    }

    @Test
    @WithMockUser(roles = "ADMIN")
    @DisplayName("관리자 메뉴의 '사용자 관리'·'감사 로그'(T08-02)·'접속 기록'(T08-02b)은 '준비 중'이 아닌 링크다")
    void sidebarLink() throws Exception {
        mockMvc.perform(get("/admin/users"))
                .andExpect(content().string(allOf(
                        not(containsString("사용자 관리 <span class=\"badge\">준비 중</span>")),
                        not(containsString("감사 로그 <span class=\"badge\">준비 중</span>")),
                        matchesPattern("(?s).*<a[^>]*href=\"/admin/audit-logs\"[^>]*>\\s*감사 로그\\s*</a>.*"),
                        not(containsString("접속 기록 <span class=\"badge\">준비 중</span>")),
                        matchesPattern("(?s).*<a[^>]*href=\"/admin/login-histories\"[^>]*>\\s*접속 기록\\s*</a>.*"))));
    }

    @Test
    @WithMockUser(roles = "USER")
    @DisplayName("일반 사용자: 403 (M02 권한)")
    void userForbidden() throws Exception {
        mockMvc.perform(get("/admin/users")).andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("비로그인: 로그인 화면으로 이동")
    void anonymousRedirected() throws Exception {
        mockMvc.perform(get("/admin/users"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/login"));
    }
}
