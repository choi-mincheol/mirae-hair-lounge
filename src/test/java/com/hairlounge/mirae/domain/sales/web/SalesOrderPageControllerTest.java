package com.hairlounge.mirae.domain.sales.web;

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
 * {@link SalesOrderPageController} 테스트 — 판매 목록·등록·수정·상세 화면 골격, 판매 ID 전달, 메뉴 활성, 비로그인 이동. (T06-04)
 *
 * <p>화면 동작(자동완성·저장·확정·취소)은 JS 가 API 로 하므로 여기서는 골격과 JS 가 찾는 요소 id·스크립트 연결을 확인한다.
 * API 동작은 {@code SalesOrderApiControllerTest}·{@code SalesOrderIntegrationTest} 가 검증한다.</p>
 */
@WebMvcTest(SalesOrderPageController.class)
@Import({SecurityConfig.class, AuthConfig.class, AuthCookieWriter.class})
class SalesOrderPageControllerTest {

    /** 사이드바 '판매 관리' 링크가 활성(is-active, aria-current) — 속성 순서와 관계없이 확인 (S-039) */
    private static final String ACTIVE_SALES_MENU =
            "(?s).*<a(?=[^>]*is-active)(?=[^>]*aria-current=\"page\")[^>]*href=\"/sales-orders\"[^>]*>\\s*판매 관리\\s*</a>.*";

    @MockitoBean
    private AuthSessionService authSessionService;

    @Autowired
    private MockMvc mockMvc;

    @Test
    @WithMockUser(roles = "USER")
    @DisplayName("목록: 200 + 검색(기간·상태 3종·정렬)·거래처 필터 표시줄·합계 2칸·표·페이지, 등록 링크, 스크립트, 메뉴 활성")
    void listPage() throws Exception {
        mockMvc.perform(get("/sales-orders"))
                .andExpect(status().isOk())
                .andExpect(view().name("sales/orders"))
                .andExpect(content().string(allOf(
                        containsString("<title>판매 관리 - 미래미용마트 ERP</title>"),
                        containsString("id=\"order-search\""),
                        containsString("id=\"search-from\""),
                        containsString("id=\"search-to\""),
                        containsString("<option value=\"DRAFT\">임시 저장</option>"),
                        containsString("<option value=\"CONFIRMED\">확정</option>"),
                        containsString("<option value=\"CANCELED\">취소</option>"),
                        containsString("<option value=\"totalAmount,desc\">합계 큰순</option>"),
                        containsString("id=\"customer-filter\""),
                        containsString("id=\"total-confirmed\""),
                        containsString("id=\"total-draft\""),
                        containsString("id=\"order-rows\""),
                        containsString("id=\"page-next\""),
                        containsString("href=\"/sales-orders/new\""),
                        containsString("src=\"/js/common/ui.js\""),
                        containsString("src=\"/js/sales/orders.js\""),
                        containsString("<meta name=\"_csrf\""),
                        matchesPattern(ACTIVE_SALES_MENU))));
    }

    @Test
    @WithMockUser(roles = "USER")
    @DisplayName("등록: 200 + 거래처·상품 자동완성(combobox)·판매일·품목 표·합계·메모·[임시 저장]·[저장 후 확정], 자동완성 → 화면 스크립트 순서 — 판매 ID 없음")
    void newPage() throws Exception {
        mockMvc.perform(get("/sales-orders/new"))
                .andExpect(status().isOk())
                .andExpect(view().name("sales/order-form"))
                .andExpect(content().string(allOf(
                        containsString("<title>판매 등록 - 미래미용마트 ERP</title>"),
                        containsString("id=\"customer-input\""),
                        containsString("id=\"customer-options\""),
                        containsString("role=\"combobox\""),
                        containsString("id=\"order-date\""),
                        containsString("id=\"item-rows\""),
                        containsString("id=\"sku-input\""),
                        containsString("id=\"sku-options\""),
                        containsString("id=\"form-total\""),
                        containsString("id=\"order-memo\""),
                        containsString("id=\"save-draft\""),
                        containsString("id=\"save-confirm\""),
                        // 자동완성 부품이 화면 스크립트보다 먼저 실리어야 한다 (defer 는 문서 순서대로 실행)
                        matchesPattern("(?s).*src=\"/js/common/autocomplete.js\".*src=\"/js/sales/order-form.js\".*"),
                        not(containsString("data-order-id")),
                        matchesPattern(ACTIVE_SALES_MENU))));
    }

    @Test
    @WithMockUser(roles = "USER")
    @DisplayName("수정: 같은 화면 + 제목 '판매 수정', 판매 ID(data-order-id), [돌아가기]는 상세로")
    void editPage() throws Exception {
        mockMvc.perform(get("/sales-orders/5/edit"))
                .andExpect(status().isOk())
                .andExpect(view().name("sales/order-form"))
                .andExpect(content().string(allOf(
                        containsString("<title>판매 수정 - 미래미용마트 ERP</title>"),
                        containsString("data-order-id=\"5\""),
                        containsString("href=\"/sales-orders/5\""),
                        containsString("id=\"form-locked\""),
                        matchesPattern(ACTIVE_SALES_MENU))));
    }

    @Test
    @WithMockUser(roles = "USER")
    @DisplayName("상세: 200 + 판매 ID, 상태별 버튼 4개(처음엔 숨김)·수정 링크, 정보·품목·금액 칸, 취소 사유 대화상자, 스크립트")
    void detailPage() throws Exception {
        mockMvc.perform(get("/sales-orders/7"))
                .andExpect(status().isOk())
                .andExpect(view().name("sales/order-detail"))
                .andExpect(content().string(allOf(
                        containsString("<title>판매 상세 - 미래미용마트 ERP</title>"),
                        containsString("data-order-id=\"7\""),
                        matchesPattern("(?s).*<a[^>]*id=\"btn-edit\"[^>]*href=\"/sales-orders/7/edit\"[^>]*hidden.*"),
                        matchesPattern("(?s).*id=\"btn-delete\"[^>]*hidden.*"),
                        matchesPattern("(?s).*id=\"btn-confirm\"[^>]*hidden.*"),
                        matchesPattern("(?s).*id=\"btn-cancel\"[^>]*hidden.*"),
                        containsString("id=\"detail-error\""),
                        containsString("id=\"item-rows\""),
                        containsString("id=\"amount-total\""),
                        containsString("<dialog id=\"cancel-dialog\""),
                        containsString("id=\"cancel-reason\""),
                        containsString("src=\"/js/sales/order-detail.js\""),
                        matchesPattern(ACTIVE_SALES_MENU))));
    }

    @Test
    @WithMockUser(roles = "USER")
    @DisplayName("판매 ID 가 숫자가 아니면 화면을 그리지 않는다 (404)")
    void nonNumericIdNotFound() throws Exception {
        mockMvc.perform(get("/sales-orders/abc"))
                .andExpect(status().isNotFound());
        mockMvc.perform(get("/sales-orders/abc/edit"))
                .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("비로그인: 네 화면 모두 로그인 화면으로 이동")
    void anonymousRedirected() throws Exception {
        for (String url : new String[]{"/sales-orders", "/sales-orders/new", "/sales-orders/5/edit", "/sales-orders/7"}) {
            mockMvc.perform(get(url))
                    .andExpect(status().is3xxRedirection())
                    .andExpect(redirectedUrl("/login"));
        }
    }
}
