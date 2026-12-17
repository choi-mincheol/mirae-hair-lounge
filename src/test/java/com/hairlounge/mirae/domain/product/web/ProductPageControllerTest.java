package com.hairlounge.mirae.domain.product.web;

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
 * {@link ProductPageController} 테스트 — 상품·카테고리 화면 골격, 역할별 관리 기능 노출, 메뉴. (T03-04)
 *
 * <p>화면 숨김은 편의일 뿐이고 실제 권한은 API 가 검사한다(ProductApiControllerTest·SecurityRulesIntegrationTest).
 * 여기서는 일반 사용자 화면에 등록·수정 대화상자 자체가 내려가지 않는지 확인한다.</p>
 */
@WebMvcTest(ProductPageController.class)
@Import({SecurityConfig.class, AuthConfig.class})
class ProductPageControllerTest {

    /** 사이드바 '상품 관리' 링크가 활성(is-active, aria-current) — 속성 순서와 관계없이 확인 */
    private static final String ACTIVE_PRODUCT_MENU =
            "(?s).*<a(?=[^>]*is-active)(?=[^>]*aria-current=\"page\")[^>]*href=\"/products\"[^>]*>\\s*상품 관리\\s*</a>.*";

    @MockitoBean
    private LoginSessionManager loginSessionManager;

    @Autowired
    private MockMvc mockMvc;

    @Test
    @WithMockUser(roles = "ADMIN")
    @DisplayName("상품 화면 — 관리자: 200 + 검색·표·페이지, 등록 버튼·상품/옵션 대화상자, 화면 스크립트(ui.js → products.js), 메뉴 활성")
    void adminSeesProductPage() throws Exception {
        mockMvc.perform(get("/products"))
                .andExpect(status().isOk())
                .andExpect(view().name("product/products"))
                .andExpect(content().string(allOf(
                        containsString("<title>상품 관리 - 미래미용마트 ERP</title>"),
                        containsString("id=\"product-search\""),
                        containsString("id=\"search-category\""),
                        containsString("id=\"product-rows\""),
                        // 쪽 넘기기: 공통 조각(fragments/list :: pagination) + 공통 스크립트가 화면 스크립트보다 먼저 (T10-02)
                        containsString("id=\"page-prev\""),
                        containsString("id=\"page-info\""),
                        containsString("id=\"page-next\""),
                        containsString("aria-describedby=\"page-info\""),
                        matchesPattern("(?s).*src=\"/js/common/list-page\\.js\".*src=\"/js/product/products\\.js\".*"),
                        containsString("id=\"product-create-open\""),
                        containsString("<dialog id=\"product-dialog\""),
                        containsString("<dialog id=\"sku-dialog\""),
                        containsString("id=\"option-same-price\""),
                        containsString("href=\"/products/categories\""),
                        containsString("src=\"/js/common/ui.js\""),
                        containsString("src=\"/js/product/products.js\""),
                        containsString("<meta name=\"_csrf\""),
                        matchesPattern(ACTIVE_PRODUCT_MENU))));
    }

    @Test
    @WithMockUser(roles = "USER")
    @DisplayName("상품 화면 — 일반 사용자: 200 (조회는 모두 가능) + 등록 버튼·관리 대화상자(상품·옵션)·관리 칸 없음 — 대화상자는 CSV 사유 대화상자 하나뿐 (T09-04b)")
    void userSeesReadOnlyProductPage() throws Exception {
        mockMvc.perform(get("/products"))
                .andExpect(status().isOk())
                .andExpect(content().string(allOf(
                        containsString("id=\"product-rows\""),
                        containsString("src=\"/js/product/products.js\""),
                        not(containsString("product-create-open")),
                        // T09-04b: 모두에게 그리는 CSV 사유 대화상자가 생겨 "<dialog 가 아예 없음" 대신
                        //          관리 대화상자 두 개가 없고 대화상자가 그 하나뿐인지 본다 (더 구체적인 확인)
                        not(containsString("id=\"product-dialog\"")),
                        not(containsString("id=\"sku-dialog\"")),
                        matchesPattern("(?s)^(?:(?!<dialog).)*<dialog id=\"export-dialog\"(?:(?!<dialog).)*$"),
                        not(containsString("col-actions-head")),
                        matchesPattern(ACTIVE_PRODUCT_MENU))));
    }

    @Test
    @WithMockUser(roles = "USER")
    @DisplayName("상품 화면 CSV 다운로드(T09-04b): 일반 사용자에게도 [CSV 다운로드] 버튼·사유 대화상자, 스크립트 순서 ui.js → download.js → products.js")
    void productExportControls() throws Exception {
        mockMvc.perform(get("/products"))
                .andExpect(status().isOk())
                .andExpect(content().string(allOf(
                        containsString("id=\"product-export\""),
                        containsString("value=\"TAX_REPORT\""),
                        containsString("id=\"export-text\""),
                        matchesPattern("(?s).*src=\"/js/common/ui\\.js\".*src=\"/js/common/download\\.js\".*src=\"/js/product/products\\.js\".*"))));
    }

    @Test
    @WithMockUser(roles = "ADMIN")
    @DisplayName("카테고리 화면 — 관리자: 200 + 표·등록 버튼·대화상자, 스크립트 연결, 메뉴는 '상품 관리' 활성")
    void adminSeesCategoryPage() throws Exception {
        mockMvc.perform(get("/products/categories"))
                .andExpect(status().isOk())
                .andExpect(view().name("product/categories"))
                .andExpect(content().string(allOf(
                        containsString("<title>카테고리 관리 - 미래미용마트 ERP</title>"),
                        containsString("id=\"category-rows\""),
                        containsString("id=\"category-create-open\""),
                        containsString("<dialog id=\"category-dialog\""),
                        containsString("src=\"/js/common/ui.js\""),
                        containsString("src=\"/js/product/categories.js\""),
                        matchesPattern(ACTIVE_PRODUCT_MENU))));
    }

    @Test
    @WithMockUser(roles = "USER")
    @DisplayName("카테고리 화면 — 일반 사용자: 200 + 등록 버튼·대화상자 없음")
    void userSeesReadOnlyCategoryPage() throws Exception {
        mockMvc.perform(get("/products/categories"))
                .andExpect(status().isOk())
                .andExpect(content().string(allOf(
                        containsString("id=\"category-rows\""),
                        not(containsString("category-create-open")),
                        not(containsString("<dialog")))));
    }

    @Test
    @WithMockUser(roles = "USER")
    @DisplayName("사이드바의 '상품 관리'·'거래처 관리'(T04-03)·'재고 관리'(T05-04)·'판매 관리'(T06-04)는 '준비 중'이 아닌 링크다")
    void sidebarLink() throws Exception {
        mockMvc.perform(get("/products"))
                .andExpect(content().string(allOf(
                        not(containsString("상품 관리 <span class=\"badge\">준비 중</span>")),
                        not(containsString("거래처 관리 <span class=\"badge\">준비 중</span>")),
                        not(containsString("재고 관리 <span class=\"badge\">준비 중</span>")),
                        containsString("href=\"/customers\""),
                        containsString("href=\"/inventories\""),
                        // T06-04 에서 판매 화면이 생겨 '준비 중' 표시 → 실제 링크로 바뀌었다 (기대값을 의도적으로 뒤집음)
                        not(containsString("판매 관리 <span class=\"badge\">준비 중</span>")),
                        containsString("href=\"/sales-orders\""))));
    }

    @Test
    @DisplayName("비로그인: 두 화면 모두 로그인 화면으로 이동")
    void anonymousRedirected() throws Exception {
        mockMvc.perform(get("/products"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/login"));
        mockMvc.perform(get("/products/categories"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/login"));
    }
}
