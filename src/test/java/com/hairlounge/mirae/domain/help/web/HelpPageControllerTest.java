package com.hairlounge.mirae.domain.help.web;

import com.hairlounge.mirae.domain.auth.service.AuthCookieWriter;
import com.hairlounge.mirae.domain.auth.service.AuthSessionService;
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

import java.util.regex.Pattern;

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
 * {@link HelpPageController} 테스트 — 사용 설명서 화면: 로그인 사용자 누구나, 관리자 절은 관리자에게만, 흐름도·화면 그림(모형). (T10-01)
 *
 * <p>메뉴마다 절이 있는지는 {@code HelpCoverageTest}.</p>
 */
@WebMvcTest(HelpPageController.class)
@Import({SecurityConfig.class, AuthConfig.class, AuthCookieWriter.class})
class HelpPageControllerTest {

    /** 좌측 메뉴 '이 화면 사용법' 이 활성이고 이 화면 자신의 절(#help, "이 설명서 사용법")로 간다 — 속성 순서와 관계없이 */
    private static final String ACTIVE_HELP_MENU =
            "(?s).*<a(?=[^>]*is-active)(?=[^>]*aria-current=\"page\")[^>]*href=\"/help#help\"[^>]*>\\s*이 화면 사용법\\s*</a>.*";
    /** 좌측 메뉴 링크 "이 화면 사용법" (설명서 본문 안내 문구와 구분 — nav-link 클래스) */
    private static final Pattern MENU_HOW_TO = Pattern.compile("<a class=\"nav-link[^\"]*\"[^>]*>\\s*이 화면 사용법\\s*</a>");

    @MockitoBean
    private AuthSessionService authSessionService;

    @Autowired
    private MockMvc mockMvc;

    @Test
    @WithMockUser(roles = "USER")
    @DisplayName("일반 사용자: 200 + 시작하기·업무 흐름·공통·업무 메뉴 절·권한 표·자주 묻는 질문·설명서 사용법, 흐름도 SVG, 검색·다른 절 안내·인쇄, 스크립트, 메뉴 활성 — 관리자 절·목차는 없음")
    void userSeesHelp() throws Exception {
        String html = mockMvc.perform(get("/help"))
                .andExpect(status().isOk())
                .andExpect(view().name("help/index"))
                .andExpect(content().string(allOf(
                        containsString("<title>사용 설명서 - 미래미용마트 ERP</title>"),
                        containsString("id=\"start\""), containsString("id=\"flow\""), containsString("id=\"common\""),
                        containsString("id=\"dashboard\""), containsString("id=\"sales\""), containsString("id=\"inventory\""),
                        containsString("id=\"products\""), containsString("id=\"customers\""), containsString("id=\"receivables\""),
                        containsString("id=\"my-password\""), containsString("id=\"roles\""), containsString("id=\"faq\""),
                        containsString("id=\"help\" data-keywords=\""), containsString("href=\"#help\""),
                        containsString("id=\"help-more\""), containsString("id=\"help-more-links\""),
                        containsString("src=\"/images/help/flow-business.svg\""),
                        containsString("src=\"/images/help/flow-sales-status.svg\""),
                        containsString("id=\"help-search\""), containsString("id=\"help-print\""),
                        matchesPattern("(?s).*src=\"/js/common/ui\\.js\".*src=\"/js/help/help\\.js\".*"),
                        matchesPattern(ACTIVE_HELP_MENU),
                        // 상단 바 [사용 설명서] 버튼 — 설명서 화면에서도 같은 자리에
                        containsString("<a class=\"btn btn-sm topbar-help\" href=\"/help\">"),
                        not(containsString("id=\"admin-users\"")), not(containsString("id=\"admin-audit-logs\"")),
                        not(containsString("id=\"admin-login-histories\"")), not(containsString("href=\"#admin-users\"")),
                        not(containsString("계정 점검</strong>")),
                        // 템플릿 파서 주석(내부 설명)은 내려가지 않는다
                        not(containsString("HelpCoverageTest")))))
                .andReturn().getResponse().getContentAsString();

        // 좌측 메뉴 도움말은 모든 화면에서 한 줄 — 설명서 화면에서도 사라지지 않는다 (2026-12-11 사용자 제보: 화면마다 메뉴 줄이 생겼다 사라짐)
        assertThat(MENU_HOW_TO.matcher(html).results().count()).as("좌측 메뉴 '이 화면 사용법' 은 정확히 한 줄").isEqualTo(1);
        assertThat(html).as("좌측 메뉴에 '사용 설명서' 링크는 없다 — 설명서 전체 입구는 상단 바 버튼 하나")
                .doesNotContainPattern("<a class=\"nav-link[^\"]*\"[^>]*>\\s*사용 설명서\\s*</a>");
    }

    @Test
    @WithMockUser(roles = "ADMIN")
    @DisplayName("관리자: 관리자 절(사용자 관리·감사 로그·접속 기록)과 목차, 관리자 안내가 보인다")
    void adminSeesAdminSections() throws Exception {
        mockMvc.perform(get("/help"))
                .andExpect(status().isOk())
                .andExpect(content().string(allOf(
                        containsString("id=\"admin-users\""), containsString("id=\"admin-audit-logs\""),
                        containsString("id=\"admin-login-histories\""), containsString("href=\"#admin-login-histories\""),
                        containsString("계정 점검</strong>"))));
    }

    @Test
    @WithMockUser
    @DisplayName("화면 그림: 메뉴 절마다 HTML·CSS 모형(.mock)으로 그리고 그림 파일(PNG)은 쓰지 않는다")
    void menuSectionsUseMockDrawings() throws Exception {
        String html = mockMvc.perform(get("/help")).andReturn().getResponse().getContentAsString();
        for (String id : new String[]{"dashboard", "sales", "inventory", "products", "customers", "receivables"}) {
            assertThat(section(html, id)).as(id + " 절").contains("class=\"mock\"");
        }
        assertThat(html).doesNotContain(".png");
    }

    @Test
    @WithMockUser(roles = "USER")
    @DisplayName("화면 그림의 검색 줄은 실제 화면 조각 — [조회]·[초기화]·체크박스까지 화면과 같고 눌리지 않음(inert), 재고 금액 카드는 일반 사용자에게 없음")
    void mockSearchBarsComeFromScreens() throws Exception {
        String html = mockMvc.perform(get("/help")).andReturn().getResponse().getContentAsString();
        assertThat(section(html, "inventory")).contains("<div class=\"mock-screen\" inert>", "id=\"inventory-search\"",
                "id=\"search-below-safety\"", "id=\"search-reset\"").doesNotContain("valuation-card");
        assertThat(section(html, "products")).contains("id=\"product-search\"", "id=\"search-reset\"");
        assertThat(section(html, "customers")).contains("id=\"customer-search\"", "id=\"search-region\"");
        assertThat(section(html, "receivables")).contains("id=\"receivable-search\"", "id=\"search-only-outstanding\"");
    }

    @Test
    @WithMockUser(roles = "ADMIN")
    @DisplayName("관리자: 재고 그림에 화면의 '전체 재고 금액' 카드도 함께 (화면과 같은 권한 규칙)")
    void adminSeesValuationInInventoryMock() throws Exception {
        String html = mockMvc.perform(get("/help")).andReturn().getResponse().getContentAsString();
        assertThat(section(html, "inventory")).contains("id=\"valuation-card\"", "전체 재고 금액");
    }

    @Test
    @DisplayName("비로그인: 로그인 화면으로 이동")
    void anonymousRedirectsToLogin() throws Exception {
        mockMvc.perform(get("/help"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/login"));
    }

    /** 절 하나의 HTML — id 부터 다음 설명서 절(help-section) 시작 전까지 (그림 안에 불러온 화면 조각의 section 에서 끊지 않게) */
    private static String section(String html, String id) {
        int start = html.indexOf("id=\"" + id + "\"");
        assertThat(start).as(id + " 절").isPositive();
        int next = html.indexOf("<section class=\"help-section", start);
        return html.substring(start, next < 0 ? html.length() : next);
    }
}
