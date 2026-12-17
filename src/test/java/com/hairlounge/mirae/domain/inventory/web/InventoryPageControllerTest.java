package com.hairlounge.mirae.domain.inventory.web;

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
 * {@link InventoryPageController} 테스트 — 재고 현황·이력 화면 골격, 역할별 차이(조정 대화상자·재고 금액은 관리자만), 메뉴 활성. (T05-04)
 */
@WebMvcTest(InventoryPageController.class)
@Import({SecurityConfig.class, AuthConfig.class})
class InventoryPageControllerTest {

    /** 사이드바 '재고 관리' 링크가 활성(is-active, aria-current) — 속성 순서와 관계없이 확인 (S-039) */
    private static final String ACTIVE_INVENTORY_MENU =
            "(?s).*<a(?=[^>]*is-active)(?=[^>]*aria-current=\"page\")[^>]*href=\"/inventories\"[^>]*>\\s*재고 관리\\s*</a>.*";

    @MockitoBean
    private LoginSessionManager loginSessionManager;

    @Autowired
    private MockMvc mockMvc;

    @Test
    @WithMockUser(roles = "USER")
    @DisplayName("일반 사용자 현황: 200 + 검색(미달·카테고리·정렬)·표·페이지, 입고 대화상자, 이력 링크, 스크립트, 메뉴 활성 — 조정 대화상자·재고 금액은 없음")
    void userSeesInventoryPage() throws Exception {
        mockMvc.perform(get("/inventories"))
                .andExpect(status().isOk())
                .andExpect(view().name("inventory/inventories"))
                .andExpect(content().string(allOf(
                        containsString("<title>재고 관리 - 미래미용마트 ERP</title>"),
                        containsString("id=\"inventory-search\""),
                        containsString("id=\"search-below-safety\""),
                        containsString("id=\"search-category\""),
                        containsString("<option value=\"quantity,asc\">현재고 적은순</option>"),
                        containsString("id=\"inventory-rows\""),
                        // 쪽 넘기기: 공통 조각(fragments/list :: pagination) + 공통 스크립트가 화면 스크립트보다 먼저 (T10-02)
                        containsString("id=\"page-prev\""),
                        containsString("id=\"page-info\""),
                        containsString("id=\"page-next\""),
                        containsString("aria-describedby=\"page-info\""),
                        matchesPattern("(?s).*src=\"/js/common/list-page\\.js\".*src=\"/js/inventory/inventories\\.js\".*"),
                        containsString("<dialog id=\"inbound-dialog\""),
                        containsString("id=\"inbound-quantity\""),
                        containsString("href=\"/inventories/transactions\""),
                        containsString("src=\"/js/common/ui.js\""),
                        containsString("src=\"/js/inventory/inventories.js\""),
                        containsString("<meta name=\"_csrf\""),
                        not(containsString("adjust-dialog")),
                        not(containsString("valuation-card")),
                        not(containsString("재고 금액")),
                        matchesPattern(ACTIVE_INVENTORY_MENU))));
    }

    @Test
    @WithMockUser(roles = "ADMIN")
    @DisplayName("관리자 현황: 같은 화면 + 조정 대화상자(방향·사유 6종) + 재고 금액 칸")
    void adminSeesAdjustAndValuation() throws Exception {
        mockMvc.perform(get("/inventories"))
                .andExpect(status().isOk())
                .andExpect(content().string(allOf(
                        containsString("<dialog id=\"inbound-dialog\""),
                        containsString("id=\"adjust-dialog\""),
                        containsString("value=\"ADJUST_OUT\" checked"),
                        containsString("value=\"ADJUST_IN\""),
                        containsString("<option value=\"DAMAGED\">파손</option>"),
                        containsString("<option value=\"ETC\">기타</option>"),
                        containsString("id=\"valuation-card\""),
                        containsString("전체 재고 금액 (매입가 기준)"),
                        // 다른 화면과 같은 순서: 머리말 → 검색 줄 → 재고 금액(요약) → 표 (2026-12-11 사용자 지시)
                        matchesPattern("(?s).*id=\"inventory-search\".*id=\"valuation-card\".*id=\"inventory-rows\".*"),
                        matchesPattern(ACTIVE_INVENTORY_MENU))));
    }

    @Test
    @WithMockUser(roles = "USER")
    @DisplayName("이력 화면: 200 + 검색(기간·유형 5종)·옵션 필터 표시줄·표·페이지, 스크립트, 메뉴 활성 — 수정·삭제 버튼 없음")
    void userSeesHistoryPage() throws Exception {
        mockMvc.perform(get("/inventories/transactions"))
                .andExpect(status().isOk())
                .andExpect(view().name("inventory/transactions"))
                .andExpect(content().string(allOf(
                        containsString("<title>재고 이력 - 미래미용마트 ERP</title>"),
                        containsString("id=\"history-search\""),
                        containsString("id=\"search-from\""),
                        containsString("id=\"search-to\""),
                        containsString("<option value=\"SALE_CANCEL_IN\">판매 취소 입고</option>"),
                        containsString("id=\"sku-filter\""),
                        containsString("id=\"history-rows\""),
                        // 쪽 넘기기: 공통 조각(fragments/list :: pagination) + 공통 스크립트가 화면 스크립트보다 먼저 (T10-02)
                        containsString("id=\"page-prev\""),
                        containsString("id=\"page-info\""),
                        containsString("id=\"page-next\""),
                        containsString("aria-describedby=\"page-info\""),
                        matchesPattern("(?s).*src=\"/js/common/list-page\\.js\".*src=\"/js/inventory/transactions\\.js\".*"),
                        containsString("href=\"/inventories\""),
                        containsString("src=\"/js/inventory/transactions.js\""),
                        not(containsString("삭제</button>")),
                        matchesPattern(ACTIVE_INVENTORY_MENU))));
    }

    @Test
    @DisplayName("비로그인: 두 화면 모두 로그인 화면으로 이동")
    void anonymousRedirected() throws Exception {
        mockMvc.perform(get("/inventories"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/login"));
        mockMvc.perform(get("/inventories/transactions"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/login"));
    }
}
