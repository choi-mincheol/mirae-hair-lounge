package com.hairlounge.mirae.domain.system.web;

import com.hairlounge.mirae.domain.auth.service.LoginSessionManager;
import com.hairlounge.mirae.global.audit.AuditAction;
import com.hairlounge.mirae.global.audit.AuditTargetType;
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

import java.util.Arrays;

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
 * {@link SystemPageController} 테스트 — 감사 로그 화면 골격·권한·메뉴, 선택지 ↔ enum 일치. (T08-02)
 */
@WebMvcTest(SystemPageController.class)
@Import({SecurityConfig.class, AuthConfig.class})
class SystemPageControllerTest {

    @MockitoBean
    private LoginSessionManager loginSessionManager;

    @Autowired
    private MockMvc mockMvc;

    @Test
    @WithMockUser(roles = "ADMIN")
    @DisplayName("관리자: 200 + 검색(기간·아이디·행위·대상)·표·페이지·상세 대화상자, 공통 부품 스크립트가 화면 스크립트보다 앞, 메뉴 '감사 로그' 활성, 수정·삭제 버튼 없음")
    void adminSeesPage() throws Exception {
        mockMvc.perform(get("/admin/audit-logs"))
                .andExpect(status().isOk())
                .andExpect(view().name("system/audit-logs"))
                .andExpect(content().string(allOf(
                        containsString("<title>감사 로그 - 미래미용마트 ERP</title>"),
                        containsString("id=\"audit-search\""),
                        containsString("id=\"search-from\""),
                        containsString("id=\"search-login-id\""),
                        containsString("id=\"search-action\""),
                        containsString("id=\"search-target-type\""),
                        containsString("id=\"audit-rows\""),
                        // 쪽 넘기기: 공통 조각(fragments/list :: pagination) + 공통 스크립트가 화면 스크립트보다 먼저 (T10-02)
                        containsString("id=\"page-prev\""),
                        containsString("id=\"page-info\""),
                        containsString("id=\"page-next\""),
                        containsString("aria-describedby=\"page-info\""),
                        matchesPattern("(?s).*src=\"/js/common/list-page\\.js\".*src=\"/js/system/audit-logs\\.js\".*"),
                        containsString("<dialog id=\"audit-detail-dialog\""),
                        containsString("id=\"audit-detail-changes\""),
                        matchesPattern("(?s).*src=\"/js/common/ui\\.js\".*src=\"/js/system/audit-logs\\.js\".*"),
                        matchesPattern("(?s).*<a(?=[^>]*is-active)(?=[^>]*aria-current=\"page\")[^>]*href=\"/admin/audit-logs\"[^>]*>\\s*감사 로그\\s*</a>.*"),
                        not(containsString("삭제</button>")),
                        not(containsString("수정</button>")))));
    }

    @Test
    @WithMockUser(roles = "ADMIN")
    @DisplayName("행위·대상 선택지는 AuditAction·AuditTargetType 값과 하나도 빠짐없이 같다 (새 값을 추가하면 화면도 같이)")
    void optionsMatchEnums() throws Exception {
        String html = mockMvc.perform(get("/admin/audit-logs")).andReturn().getResponse().getContentAsString();

        Arrays.stream(AuditAction.values()).forEach(a -> assertThat(html).contains("<option value=\"" + a.name() + "\">"));
        Arrays.stream(AuditTargetType.values()).forEach(t -> assertThat(html).contains("<option value=\"" + t.name() + "\">"));
        // 선택지 수 = enum 수 + "전체" 2개 (행위·대상)
        long options = html.lines().filter(l -> l.contains("<option value=")).count();
        assertThat(options).isEqualTo(AuditAction.values().length + AuditTargetType.values().length + 2);
    }

    @Test
    @WithMockUser(roles = "USER")
    @DisplayName("일반 사용자: 403 (M09 권한)")
    void userForbidden() throws Exception {
        mockMvc.perform(get("/admin/audit-logs")).andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("비로그인: 로그인 화면으로 이동")
    void anonymousRedirected() throws Exception {
        mockMvc.perform(get("/admin/audit-logs")).andExpect(status().is3xxRedirection()).andExpect(redirectedUrl("/login"));
    }

    // ===== 접속 기록 화면 (T08-02b) =====

    @Test
    @WithMockUser(roles = "ADMIN")
    @DisplayName("접속 기록(관리자): 200 + 반복 실패 표·검색(기간·아이디·이벤트·IP)·목록·페이지, 스크립트 순서, 메뉴 '접속 기록' 활성, 수정·삭제 버튼 없음")
    void adminSeesLoginHistoryPage() throws Exception {
        mockMvc.perform(get("/admin/login-histories"))
                .andExpect(status().isOk())
                .andExpect(view().name("system/login-histories"))
                .andExpect(content().string(allOf(
                        containsString("<title>접속 기록 - 미래미용마트 ERP</title>"),
                        // 토큰 재사용 경고는 세션 방식(T11-01)에서 없어졌다
                        not(containsString("token-reuse")),
                        containsString("id=\"repeated-rows\""),
                        containsString("id=\"login-search\""),
                        // 순서: 검색 줄 → 반복 실패 카드 → 목록 — 다른 화면과 같게 검색 줄이 머리말 바로 아래 (2026-12-11 사용자 지시)
                        matchesPattern("(?s).*id=\"login-search\".*id=\"repeated-rows\".*id=\"login-rows\".*"),
                        containsString("id=\"search-from\""),
                        containsString("id=\"search-login-id\""),
                        containsString("id=\"search-event\""),
                        containsString("id=\"search-ip\""),
                        containsString("id=\"login-rows\""),
                        // 쪽 넘기기: 공통 조각(fragments/list :: pagination) + 공통 스크립트가 화면 스크립트보다 먼저 (T10-02)
                        containsString("id=\"page-prev\""),
                        containsString("id=\"page-info\""),
                        containsString("id=\"page-next\""),
                        containsString("aria-describedby=\"page-info\""),
                        matchesPattern("(?s).*src=\"/js/common/list-page\\.js\".*src=\"/js/system/login-histories\\.js\".*"),
                        matchesPattern("(?s).*src=\"/js/common/ui\\.js\".*src=\"/js/system/login-histories\\.js\".*"),
                        matchesPattern("(?s).*<a(?=[^>]*is-active)(?=[^>]*aria-current=\"page\")[^>]*href=\"/admin/login-histories\"[^>]*>\\s*접속 기록\\s*</a>.*"),
                        not(containsString("삭제</button>")),
                        not(containsString("수정</button>")))));
    }

    @Test
    @WithMockUser(roles = "ADMIN")
    @DisplayName("접속 기록 이벤트 선택지는 LoginEventType 값과 하나도 빠짐없이 같다 (+ 전체)")
    void loginEventOptionsMatchEnum() throws Exception {
        String html = mockMvc.perform(get("/admin/login-histories")).andReturn().getResponse().getContentAsString();

        Arrays.stream(com.hairlounge.mirae.domain.auth.domain.LoginEventType.values())
                .forEach(e -> assertThat(html).contains("<option value=\"" + e.name() + "\">"));
        long options = html.lines().filter(l -> l.contains("<option value=")).count();
        assertThat(options).isEqualTo(com.hairlounge.mirae.domain.auth.domain.LoginEventType.values().length + 1);
    }

    @Test
    @WithMockUser(roles = "USER")
    @DisplayName("접속 기록: 일반 사용자 403")
    void userForbiddenLoginHistories() throws Exception {
        mockMvc.perform(get("/admin/login-histories")).andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("접속 기록: 비로그인은 로그인 화면으로")
    void anonymousRedirectedLoginHistories() throws Exception {
        mockMvc.perform(get("/admin/login-histories")).andExpect(status().is3xxRedirection()).andExpect(redirectedUrl("/login"));
    }
}
