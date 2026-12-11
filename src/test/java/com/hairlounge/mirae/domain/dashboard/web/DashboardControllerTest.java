package com.hairlounge.mirae.domain.dashboard.web;

import com.hairlounge.mirae.domain.auth.service.AuthSessionService;
import com.hairlounge.mirae.domain.auth.service.AuthCookieWriter;
import com.hairlounge.mirae.global.config.AuthConfig;
import com.hairlounge.mirae.global.config.SecurityConfig;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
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
 * {@link DashboardController} 와 공통 레이아웃(fragments/layout.html) 렌더링 테스트. (T00-06, T07-02 대시보드 골격)
 *
 * <p>대시보드 화면을 통해 공통 레이아웃이 의도대로 조립되는지 확인한다.</p>
 * <ul>
 *   <li>공통 CSS·JS 가 저장소 내부 경로로 연결되는지 (외부 CDN 없음)</li>
 *   <li>api.js 가 읽을 CSRF 토큰 메타 태그가 들어가는지, 로그아웃이 CSRF 가 포함된 POST 폼인지</li>
 *   <li>관리자 메뉴가 ADMIN 에게만 보이는지</li>
 * </ul>
 */
@WebMvcTest(DashboardController.class)
@Import({SecurityConfig.class, AuthConfig.class, AuthCookieWriter.class})
class DashboardControllerTest {

    /** SecurityConfig 의 JWT 인증 필터가 쓰는 구성요소 (이 테스트에서는 쿠키 인증을 쓰지 않으므로 Mock) */
    @MockitoBean
    private AuthSessionService authSessionService;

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
    @DisplayName("도움말 링크(T10-01): 상단 바 [? 사용 설명서] 강조 버튼 → /help, 좌측 메뉴는 '이 화면 사용법' 한 줄 → 지금 메뉴의 절(/help#dashboard), 활성 아님")
    void helpLinks() throws Exception {
        mockMvc.perform(get("/dashboard"))
                .andExpect(status().isOk())
                .andExpect(content().string(allOf(
                        containsString("<a class=\"btn btn-sm topbar-help\" href=\"/help\"><span class=\"topbar-help-icon\" aria-hidden=\"true\">?</span>사용 설명서</a>"),
                        matchesPattern("(?s).*<a class=\"nav-link\"\\s+href=\"/help#dashboard\">이 화면 사용법</a>.*"),
                        // 같은 곳으로 가는 링크를 두 개 두지 않는다 — 좌측 메뉴에 '사용 설명서' 없음
                        not(matchesPattern("(?s).*<a class=\"nav-link[^\"]*\"[^>]*>\\s*사용 설명서\\s*</a>.*")))));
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
                // 메뉴 영역의 고유 표시로 확인한다 (본문 문구와 겹치지 않게 — S-038)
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
    @WithMockUser(roles = "USER")
    @DisplayName("대시보드 골격(T07-02): 요약 카드 4개·일별 차트·재고 부족·TOP5·서버 상태 자리, 카드는 조건이 걸린 목록으로 링크, 공통 도우미(ui.js)가 화면 스크립트보다 앞, 임시 카드 없음")
    void dashboardSkeleton() throws Exception {
        mockMvc.perform(get("/dashboard"))
                .andExpect(status().isOk())
                .andExpect(content().string(allOf(
                        containsString("id=\"kpi-today-sales\""),
                        containsString("id=\"kpi-month-sales\""),
                        containsString("id=\"kpi-month-delta\""),
                        containsString("id=\"kpi-draft-count\""),
                        containsString("id=\"kpi-low-stock-count\""),
                        containsString("id=\"dash-refresh\""),
                        containsString("id=\"daily-chart\""),
                        containsString("id=\"low-stock-list\""),
                        containsString("id=\"top-products\""),
                        containsString("id=\"top-customers\""),
                        containsString("id=\"server-status\""),
                        // 미확정 → 판매 목록(임시 저장만), 재고 부족 → 재고 현황(미달만) — 목록 JS 가 이 주소 조건을 읽는다 (속성 순서 무관, S-039)
                        matchesPattern("(?s).*<a(?=[^>]*id=\"kpi-draft-link\")[^>]*href=\"/sales-orders\\?status=DRAFT\".*"),
                        matchesPattern("(?s).*<a(?=[^>]*id=\"kpi-low-stock-link\")[^>]*href=\"/inventories\\?belowSafety=true\".*"),
                        matchesPattern("(?s).*src=\"/js/common/ui\\.js\".*src=\"/js/dashboard/index\\.js\".*"),
                        not(containsString("준비 중인 기능")))));
    }

    @Test
    @WithMockUser(roles = "USER")
    @DisplayName("재구매 알림 칸(T09-03): 일반 사용자 대시보드에도 \"이번 주 연락할 미용실\" 목록·개수 자리와 계산 기준 안내가 있다")
    void repurchaseCard() throws Exception {
        mockMvc.perform(get("/dashboard"))
                .andExpect(status().isOk())
                .andExpect(content().string(allOf(
                        containsString("이번 주 연락할 미용실"),
                        containsString("id=\"repurchase-list\""),
                        containsString("id=\"repurchase-count\""),
                        containsString("최근 6개월 동안 두 번 이상 산 거래처"))));
    }

    @Test
    @WithMockUser(roles = "USER")
    @DisplayName("일반 사용자 대시보드에는 계정 점검 칸(잠긴·90일 미접속)과 사용자 관리 링크가 아예 없다")
    void adminTodoHiddenForUser() throws Exception {
        mockMvc.perform(get("/dashboard"))
                .andExpect(status().isOk())
                .andExpect(content().string(allOf(
                        not(containsString("id=\"admin-todo\"")),
                        not(containsString("id=\"admin-locked\"")),
                        not(containsString("id=\"admin-inactive\"")),
                        not(containsString("href=\"/admin/users\"")))));
    }

    @Test
    @WithMockUser(roles = "ADMIN")
    @DisplayName("관리자 대시보드에는 계정 점검 칸(잠긴·90일 미접속)과 사용자 관리 이동 버튼이 있다")
    void adminTodoVisibleForAdmin() throws Exception {
        mockMvc.perform(get("/dashboard"))
                .andExpect(status().isOk())
                .andExpect(content().string(allOf(
                        containsString("id=\"admin-todo\""),
                        containsString("id=\"admin-locked\""),
                        containsString("id=\"admin-inactive\""),
                        containsString("사용자 관리로 이동"))));
    }

    @Test
    @DisplayName("막대 단계: 화면 JS 의 단계 수(LEVELS = 20)와 CSS 의 data-level 0~20 규칙(5% 단위)이 맞는다 — CSP 로 style 속성 대신 단계 규칙을 쓰므로")
    void barLevelsMatchBetweenScriptAndCss() throws Exception {
        String js = Files.readString(Path.of("src/main/resources/static/js/dashboard/index.js"));
        String css = Files.readString(Path.of("src/main/resources/static/css/app.css"));
        assertThat(js).contains("const LEVELS = 20;");
        for (int i = 0; i <= 20; i++) {
            assertThat(css).contains("[data-level=\"" + i + "\"] { --level: " + (i * 5) + "%; }");
        }
        assertThat(css).doesNotContain("[data-level=\"21\"]");
    }

    @Test
    @DisplayName("로그인하지 않고 화면을 열면 로그인 화면으로 이동한다")
    void unauthenticatedScreenRedirectsToLogin() throws Exception {
        mockMvc.perform(get("/dashboard").accept(MediaType.TEXT_HTML))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/login"));
    }
}
