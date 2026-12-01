package com.hairlounge.mirae.domain.dashboard.web;

import com.hairlounge.mirae.domain.auth.service.SessionStore;
import com.hairlounge.mirae.global.config.AuthConfig;
import com.hairlounge.mirae.global.config.SecurityConfig;
import com.hairlounge.mirae.global.security.jwt.JwtProvider;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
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
 * {@link DashboardController} 와 공통 레이아웃(fragments/layout.html) 렌더링 테스트. (T00-06)
 *
 * <p>대시보드 화면을 통해 공통 레이아웃이 의도대로 조립되는지 확인한다.</p>
 * <ul>
 *   <li>공통 CSS·JS 가 저장소 내부 경로로 연결되는지 (외부 CDN 없음)</li>
 *   <li>api.js 가 읽을 CSRF 토큰 메타 태그가 들어가는지, 로그아웃이 CSRF 가 포함된 POST 폼인지</li>
 *   <li>관리자 메뉴가 ADMIN 에게만 보이는지</li>
 * </ul>
 */
@WebMvcTest(DashboardController.class)
@Import({SecurityConfig.class, AuthConfig.class})
class DashboardControllerTest {

    /** SecurityConfig 의 JWT 인증 필터가 쓰는 구성요소 — 이 테스트는 @WithMockUser 로 인증하므로 Mock 으로 둔다 */
    @MockitoBean
    private JwtProvider jwtProvider;
    @MockitoBean
    private SessionStore sessionStore;

    /** 좌측 메뉴의 관리자 영역 제목 (ADMIN 에게만 렌더링) */
    private static final String ADMIN_MENU_SECTION = "<p class=\"nav-section\">관리자</p>";

    @Autowired
    private MockMvc mockMvc;

    @Test
    @WithMockUser
    @DisplayName("처음 화면(/)은 대시보드로 이동한다")
    void rootRedirectsToDashboard() throws Exception {
        mockMvc.perform(get("/"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/dashboard"));
    }

    @Test
    @WithMockUser(username = "choi")
    @DisplayName("대시보드는 공통 레이아웃(상단 바·메뉴)과 저장소 내부의 CSS·JS 로 렌더링된다")
    void dashboardRendersWithCommonLayout() throws Exception {
        mockMvc.perform(get("/dashboard"))
                .andExpect(status().isOk())
                .andExpect(view().name("dashboard/index"))
                .andExpect(content().string(allOf(
                        containsString("<title>대시보드 - 미래미용마트 ERP</title>"),
                        containsString("href=\"/css/app.css\""),
                        containsString("src=\"/js/common/notify.js\""),
                        containsString("src=\"/js/common/api.js\""),
                        containsString("src=\"/js/dashboard/index.js\""),
                        // 상단 바: 로그인 사용자 이름
                        containsString("choi"),
                        // 좌측 메뉴: 현재 화면 표시
                        containsString("aria-current=\"page\""),
                        // 템플릿 파서 주석은 브라우저로 전송되지 않는다 (내부 설명 비노출)
                        not(containsString("TemplateSecurityRulesTest")))));
    }

    @Test
    @WithMockUser
    @DisplayName("api.js 가 쓸 CSRF 토큰이 메타 태그로 들어가고, 로그아웃은 CSRF 토큰을 포함한 POST 폼이다")
    void csrfTokenIsExposedToScriptsAndLogoutIsPost() throws Exception {
        mockMvc.perform(get("/dashboard"))
                .andExpect(status().isOk())
                .andExpect(content().string(allOf(
                        matchesPattern("(?s).*<meta name=\"_csrf\" content=\"[^\"]+\">.*"),
                        // 헤더 이름은 CSRF 저장소에 따라 다르다 (실제 설정은 X-XSRF-TOKEN — CsrfRealServerIntegrationTest 에서 확인.
                        // MockMvc 는 테스트 도우미가 저장소를 바꿔 끼워 값이 다를 수 있어 여기서는 존재만 확인)
                        matchesPattern("(?s).*<meta name=\"_csrf_header\" content=\"X-[A-Z]+-TOKEN\">.*"),
                        matchesPattern("(?s).*<form action=\"/logout\" method=\"post\".*name=\"_csrf\".*</form>.*"))));
    }

    @Test
    @WithMockUser(roles = "USER")
    @DisplayName("일반 사용자에게는 관리자 메뉴가 보이지 않는다")
    void adminMenuHiddenForUser() throws Exception {
        mockMvc.perform(get("/dashboard"))
                .andExpect(status().isOk())
                // 대시보드 본문("준비 중인 기능")에도 "사용자 관리" 문구가 있으므로 메뉴 영역의 고유 표시로 확인한다
                .andExpect(content().string(allOf(
                        not(containsString(ADMIN_MENU_SECTION)),
                        not(containsString("감사 로그")),
                        not(containsString("접속 기록")))));
    }

    @Test
    @WithMockUser(roles = "ADMIN")
    @DisplayName("관리자에게는 관리자 메뉴가 보인다")
    void adminMenuVisibleForAdmin() throws Exception {
        mockMvc.perform(get("/dashboard"))
                .andExpect(status().isOk())
                .andExpect(content().string(allOf(
                        containsString(ADMIN_MENU_SECTION),
                        containsString("감사 로그"),
                        containsString("접속 기록"))));
    }

    @Test
    @DisplayName("로그인하지 않고 화면을 열면 로그인 화면으로 이동한다")
    void unauthenticatedScreenRedirectsToLogin() throws Exception {
        mockMvc.perform(get("/dashboard").accept(MediaType.TEXT_HTML))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/login"));
    }
}
