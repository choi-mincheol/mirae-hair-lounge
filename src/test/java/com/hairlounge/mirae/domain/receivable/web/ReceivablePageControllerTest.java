package com.hairlounge.mirae.domain.receivable.web;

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
 * 외상(미수금)·수금 화면 골격 테스트 (T09-01b — M08 2장).
 *
 * <p>화면은 골격만 그리고 데이터는 JS 가 API 로 불러온다. 여기서는 화면에 필요한 칸·대화상자·스크립트,
 * 사이드 메뉴 활성 표시(두 화면 모두 '미수금 관리'), 관리자에게만 그리는 삭제 표시, 비로그인 차단을 확인한다.</p>
 */
@WebMvcTest(ReceivablePageController.class)
@Import({SecurityConfig.class, AuthConfig.class})
class ReceivablePageControllerTest {

    /** 사이드바 '미수금 관리' 링크가 활성(is-active, aria-current) — 속성 순서와 관계없이 확인 (S-039) */
    private static final String ACTIVE_RECEIVABLE_MENU =
            "(?s).*<a(?=[^>]*is-active)(?=[^>]*aria-current=\"page\")[^>]*href=\"/receivables\"[^>]*>\\s*미수금 관리\\s*</a>.*";

    @MockitoBean
    private LoginSessionManager loginSessionManager;

    @Autowired
    private MockMvc mockMvc;

    @Test
    @WithMockUser(roles = "USER")
    @DisplayName("미수금 현황: 기준일·검색·정렬·'잔액 있는 거래처만'(기본 켜짐)·합계 3개·표·페이지, 수금 등록 대화상자(거래처 검색·수금일·금액·방법·메모 금융정보 금지 안내), 수금 내역 링크, 자동완성 → 화면 스크립트 순서, 메뉴 활성")
    void userSeesReceivablesPage() throws Exception {
        mockMvc.perform(get("/receivables"))
                .andExpect(status().isOk())
                .andExpect(view().name("receivable/receivables"))
                .andExpect(content().string(allOf(
                        containsString("<title>미수금 관리 - 미래미용마트 ERP</title>"),
                        containsString("id=\"search-as-of\""),
                        containsString("<option value=\"outstanding,desc\" selected"),
                        matchesPattern("(?s).*<input(?=[^>]*id=\"search-only-outstanding\")(?=[^>]*checked)[^>]*>.*"),
                        containsString("id=\"total-sales\""),
                        containsString("id=\"total-receipts\""),
                        containsString("id=\"total-outstanding\""),
                        containsString("id=\"receivable-rows\""),
                        // 쪽 넘기기: 공통 조각(fragments/list :: pagination) + 공통 스크립트가 화면 스크립트보다 먼저 (T10-02)
                        containsString("id=\"page-prev\""),
                        containsString("id=\"page-info\""),
                        containsString("id=\"page-next\""),
                        containsString("aria-describedby=\"page-info\""),
                        matchesPattern("(?s).*src=\"/js/common/list-page\\.js\".*src=\"/js/receivable/receivables\\.js\".*"),
                        containsString("id=\"receipt-create-open\""),
                        containsString("<dialog id=\"receipt-dialog\""),
                        containsString("id=\"receipt-customer-input\""),
                        containsString("id=\"receipt-date\""),
                        containsString("id=\"receipt-amount\""),
                        containsString("<option value=\"TRANSFER\" selected>계좌이체</option>"),
                        containsString("id=\"receipt-memo\""),
                        containsString("계좌번호·카드번호 같은 금융정보는 적지 마세요"),
                        containsString("href=\"/receipts\""),
                        matchesPattern("(?s).*src=\"/js/common/ui\\.js\".*src=\"/js/common/autocomplete\\.js\".*src=\"/js/receivable/receivables\\.js\".*"),
                        containsString("<meta name=\"_csrf\""),
                        matchesPattern(ACTIVE_RECEIVABLE_MENU))));
    }

    @Test
    @WithMockUser(roles = "USER")
    @DisplayName("수금 내역(일반 사용자): 검색·기간·방법·정렬·거래처 표시줄·합계·표·페이지, 미수금 관리 링크, 스크립트, 메뉴 활성 — 삭제 표시(관리자 표시) 없음, 등록 대화상자 없음")
    void userSeesReceiptsPage() throws Exception {
        mockMvc.perform(get("/receipts"))
                .andExpect(status().isOk())
                .andExpect(view().name("receivable/receipts"))
                .andExpect(content().string(allOf(
                        containsString("<title>수금 내역 - 미래미용마트 ERP</title>"),
                        containsString("id=\"search-from\""),
                        containsString("id=\"search-to\""),
                        containsString("id=\"search-method\""),
                        containsString("<option value=\"receiptDate,desc\" selected"),
                        containsString("id=\"customer-filter\""),
                        containsString("id=\"total-amount\""),
                        containsString("id=\"receipt-rows\""),
                        // 쪽 넘기기: 공통 조각(fragments/list :: pagination) + 공통 스크립트가 화면 스크립트보다 먼저 (T10-02)
                        containsString("id=\"page-prev\""),
                        containsString("id=\"page-info\""),
                        containsString("id=\"page-next\""),
                        containsString("aria-describedby=\"page-info\""),
                        matchesPattern("(?s).*src=\"/js/common/list-page\\.js\".*src=\"/js/receivable/receipts\\.js\".*"),
                        containsString("href=\"/receivables\""),
                        containsString("src=\"/js/receivable/receipts.js\""),
                        not(containsString("receipt-admin-mode")),
                        not(containsString("<dialog")),
                        matchesPattern(ACTIVE_RECEIVABLE_MENU))));
    }

    @Test
    @WithMockUser(roles = "ADMIN")
    @DisplayName("수금 내역(관리자): 관리자 표시가 있어 receipts.js 가 줄마다 [삭제] 를 그린다")
    void adminSeesAdminMode() throws Exception {
        mockMvc.perform(get("/receipts"))
                .andExpect(status().isOk())
                .andExpect(content().string(allOf(
                        containsString("id=\"receipt-admin-mode\""),
                        matchesPattern(ACTIVE_RECEIVABLE_MENU))));
    }

    @Test
    @DisplayName("비로그인: 두 화면 모두 로그인 화면으로 이동")
    void anonymousRedirected() throws Exception {
        mockMvc.perform(get("/receivables"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/login"));
        mockMvc.perform(get("/receipts"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/login"));
    }
}
