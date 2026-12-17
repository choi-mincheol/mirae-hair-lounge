package com.hairlounge.mirae.domain.customer.web;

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
 * {@link CustomerPageController} 테스트 — 거래처 화면 골격, 역할별 노출, 메뉴 활성, 비로그인 이동. (T04-03)
 * ({@code @WebMvcTest} + 실제 SecurityConfig)
 */
@WebMvcTest(CustomerPageController.class)
@Import({SecurityConfig.class, AuthConfig.class})
class CustomerPageControllerTest {

    /** 사이드바 '거래처 관리' 링크가 활성(is-active, aria-current) — 속성 순서와 관계없이 확인 (S-039) */
    private static final String ACTIVE_CUSTOMER_MENU =
            "(?s).*<a(?=[^>]*is-active)(?=[^>]*aria-current=\"page\")[^>]*href=\"/customers\"[^>]*>\\s*거래처 관리\\s*</a>.*";

    @MockitoBean
    private LoginSessionManager loginSessionManager;

    @Autowired
    private MockMvc mockMvc;

    @Test
    @WithMockUser(roles = "USER")
    @DisplayName("일반 사용자: 200 + 검색·표·페이지, 등록 버튼·상세/등록 대화상자(등록·수정은 모두 가능), 개인정보 안내, 스크립트, 메뉴 활성 — 관리자 표시는 없음")
    void userSeesCustomerPage() throws Exception {
        mockMvc.perform(get("/customers"))
                .andExpect(status().isOk())
                .andExpect(view().name("customer/customers"))
                .andExpect(content().string(allOf(
                        containsString("<title>거래처 관리 - 미래미용마트 ERP</title>"),
                        containsString("id=\"customer-search\""),
                        containsString("id=\"search-region\""),
                        containsString("<option value=\"ACTIVE\" selected"),
                        containsString("id=\"customer-rows\""),
                        // 쪽 넘기기: 공통 조각(fragments/list :: pagination) + 공통 스크립트가 화면 스크립트보다 먼저 (T10-02)
                        containsString("id=\"page-prev\""),
                        containsString("id=\"page-info\""),
                        containsString("id=\"page-next\""),
                        containsString("aria-describedby=\"page-info\""),
                        matchesPattern("(?s).*src=\"/js/common/list-page\\.js\".*src=\"/js/customer/customers\\.js\".*"),
                        containsString("id=\"customer-create-open\""),
                        containsString("<dialog id=\"customer-detail-dialog\""),
                        containsString("<dialog id=\"customer-dialog\""),
                        containsString("id=\"detail-unmask\""),
                        containsString("개인정보는 메모에 적지 마세요"),
                        containsString("src=\"/js/common/ui.js\""),
                        containsString("src=\"/js/customer/customers.js\""),
                        containsString("<meta name=\"_csrf\""),
                        not(containsString("customer-admin-mode")),
                        matchesPattern(ACTIVE_CUSTOMER_MENU))));
    }

    @Test
    @WithMockUser(roles = "USER")
    @DisplayName("거래처 화면 CSV 다운로드(T09-04b): 일반 사용자에게도 [CSV 다운로드] 버튼·사유 대화상자, 스크립트 순서 ui.js → download.js → customers.js")
    void customerExportControls() throws Exception {
        mockMvc.perform(get("/customers"))
                .andExpect(status().isOk())
                .andExpect(content().string(allOf(
                        containsString("id=\"customer-export\""),
                        containsString("<dialog id=\"export-dialog\""),
                        containsString("value=\"OTHER\""),
                        matchesPattern("(?s).*src=\"/js/common/ui\\.js\".*src=\"/js/common/download\\.js\".*src=\"/js/customer/customers\\.js\".*"))));
    }

    @Test
    @WithMockUser(roles = "ADMIN")
    @DisplayName("관리자: 같은 화면 + 관리자 표시(customers.js 가 비활성·삭제 버튼을 그림)")
    void adminSeesAdminMode() throws Exception {
        mockMvc.perform(get("/customers"))
                .andExpect(status().isOk())
                .andExpect(content().string(allOf(
                        containsString("id=\"customer-admin-mode\""),
                        containsString("<dialog id=\"customer-dialog\""),
                        matchesPattern(ACTIVE_CUSTOMER_MENU))));
    }

    @Test
    @DisplayName("비로그인: 로그인 화면으로 이동")
    void anonymousRedirected() throws Exception {
        mockMvc.perform(get("/customers"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/login"));
    }
}
