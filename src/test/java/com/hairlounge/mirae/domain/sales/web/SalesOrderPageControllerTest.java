package com.hairlounge.mirae.domain.sales.web;

import com.hairlounge.mirae.domain.auth.service.LoginSessionManager;
import com.hairlounge.mirae.domain.customer.dto.CustomerStatementInfo;
import com.hairlounge.mirae.domain.customer.service.CustomerQueryService;
import com.hairlounge.mirae.domain.sales.domain.SalesOrderStatus;
import com.hairlounge.mirae.domain.sales.dto.SalesOrderItemResponse;
import com.hairlounge.mirae.domain.sales.dto.SalesOrderResponse;
import com.hairlounge.mirae.domain.sales.service.CompanyProperties;
import com.hairlounge.mirae.domain.sales.service.SalesOrderQueryService;
import com.hairlounge.mirae.domain.user.domain.UserRole;
import com.hairlounge.mirae.global.config.AuthConfig;
import com.hairlounge.mirae.global.config.SecurityConfig;
import com.hairlounge.mirae.global.error.BusinessException;
import com.hairlounge.mirae.global.error.ErrorCode;
import com.hairlounge.mirae.global.security.LoginUser;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;

import static org.hamcrest.Matchers.allOf;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.matchesPattern;
import static org.hamcrest.Matchers.not;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;

/**
 * {@link SalesOrderPageController} 테스트 — 판매 목록·등록·수정·상세 화면 골격, 판매 ID 전달, 메뉴 활성, 비로그인 이동 (T06-04),
 * 거래명세서 인쇄 화면(T06-05 — 서버가 내용까지 그림: 공급자·공급받는자·품목·금액, 확정 건만, 없는 판매 404).
 *
 * <p>화면 동작(자동완성·저장·확정·취소)은 JS 가 API 로 하므로 여기서는 골격과 JS 가 찾는 요소 id·스크립트 연결을 확인한다.
 * API 동작은 {@code SalesOrderApiControllerTest}·{@code SalesOrderIntegrationTest} 가 검증한다.</p>
 */
@WebMvcTest(SalesOrderPageController.class)
@Import({SecurityConfig.class, AuthConfig.class})
class SalesOrderPageControllerTest {

    /** 사이드바 '판매 관리' 링크가 활성(is-active, aria-current) — 속성 순서와 관계없이 확인 (S-039) */
    private static final String ACTIVE_SALES_MENU =
            "(?s).*<a(?=[^>]*is-active)(?=[^>]*aria-current=\"page\")[^>]*href=\"/sales-orders\"[^>]*>\\s*판매 관리\\s*</a>.*";

    @MockitoBean
    private LoginSessionManager loginSessionManager;

    @MockitoBean
    private SalesOrderQueryService salesOrderQueryService;

    @MockitoBean
    private CustomerQueryService customerQueryService;

    @MockitoBean
    private CompanyProperties companyProperties;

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
                        // 쪽 넘기기: 공통 조각(fragments/list :: pagination) + 공통 스크립트가 화면 스크립트보다 먼저 (T10-02)
                        containsString("id=\"page-prev\""),
                        containsString("id=\"page-info\""),
                        containsString("id=\"page-next\""),
                        containsString("aria-describedby=\"page-info\""),
                        matchesPattern("(?s).*src=\"/js/common/list-page\\.js\".*src=\"/js/sales/orders\\.js\".*"),
                        containsString("href=\"/sales-orders/new\""),
                        containsString("src=\"/js/common/ui.js\""),
                        containsString("src=\"/js/sales/orders.js\""),
                        containsString("<meta name=\"_csrf\""),
                        matchesPattern(ACTIVE_SALES_MENU))));
    }

    @Test
    @WithMockUser(roles = "USER")
    @DisplayName("목록 CSV 다운로드(T09-04): 일반 사용자에게도 [CSV 다운로드] 버튼·사유 대화상자(사유 4가지·기타 입력 50자·오류 칸), 스크립트 순서 ui.js → download.js → orders.js")
    void listPageExport() throws Exception {
        mockMvc.perform(get("/sales-orders"))
                .andExpect(status().isOk())
                .andExpect(content().string(allOf(
                        containsString("id=\"order-export\""),
                        containsString("<dialog id=\"export-dialog\""),
                        containsString("value=\"TAX_REPORT\""),
                        containsString("value=\"BOOKKEEPING\""),
                        containsString("value=\"BACKUP\""),
                        containsString("value=\"OTHER\""),
                        matchesPattern("(?s).*<input id=\"export-text\"[^>]*maxlength=\"50\".*"),
                        containsString("id=\"export-error\""),
                        containsString("감사 로그에 남습니다"),
                        matchesPattern("(?s).*src=\"/js/common/ui\\.js\".*src=\"/js/common/download\\.js\".*src=\"/js/sales/orders\\.js\".*"))));
    }

    @Test
    @WithMockUser(roles = "USER")
    @DisplayName("등록: 200 + 거래처·상품 자동완성(combobox)·판매일·품목 표·합계·메모·[임시 저장]·[저장 후 확정]·지난번 판매 단가 안내(T09-07), 자동완성 → 화면 스크립트 순서 — 판매 ID 없음")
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
                        // 지난번 판매 단가 안내 (T09-07 — 표시는 order-form.js 가 그린다)
                        containsString("\"지난번 n원\" 을 누르면 그 단가가 들어갑니다"),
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
        for (String url : new String[]{"/sales-orders", "/sales-orders/new", "/sales-orders/5/edit", "/sales-orders/7",
                "/sales-orders/7/statement"}) {
            mockMvc.perform(get(url))
                    .andExpect(status().is3xxRedirection())
                    .andExpect(redirectedUrl("/login"));
        }
    }

    // ===== 거래명세서 (T06-05) =====

    @Test
    @DisplayName("명세서(확정): 공급자(설정값)·공급받는자(대표자명 원문)·품목(규격·단위·천 단위)·공급가액/세액/합계·비고·인수자 — 둘째 장은 숨김, 사이드바 없음, 조회 기록용으로 사용자·판매번호 전달")
    void statementConfirmed() throws Exception {
        given(salesOrderQueryService.detail(7L)).willReturn(order(SalesOrderStatus.CONFIRMED));
        given(customerQueryService.findForStatement(3L, 11L, "SO-20261208-0007")).willReturn(Optional.of(new CustomerStatementInfo(
                "C-0011", "헤어살롱 봄", "234-56-78901", "김민희", "수원시 팔달구 1 2층", "031-123-4567")));
        given(companyProperties.name()).willReturn("미래미용마트");
        given(companyProperties.businessNo()).willReturn("123-45-67890");
        given(companyProperties.ownerName()).willReturn("최대표");
        given(companyProperties.address()).willReturn("서울시 중구 1");
        given(companyProperties.tel()).willReturn("02-123-4567");
        given(companyProperties.isConfigured()).willReturn(true);

        mockMvc.perform(get("/sales-orders/7/statement").with(authentication(as(UserRole.USER))))
                .andExpect(status().isOk())
                .andExpect(view().name("sales/statement"))
                .andExpect(content().string(allOf(
                        containsString("<title>거래명세서 SO-20261208-0007 - 미래미용마트 ERP</title>"),
                        containsString("거 래 명 세 서"),
                        containsString("(공급받는자 보관용)"),
                        containsString("(공급자 보관용)"),
                        // 둘째 장(공급자 보관용)은 처음엔 숨김 — 체크박스로 켠다
                        matchesPattern("(?s).*<section class=\"statement-sheet\" data-copy=\"supplier\" hidden.*"),
                        not(matchesPattern("(?s).*data-copy=\"receiver\" hidden.*")),
                        containsString("2026년 12월 08일"),
                        containsString("<td>123-45-67890</td>"),
                        containsString("<td>미래미용마트</td>"),
                        containsString("<td>최대표</td>"),
                        containsString("<td>234-56-78901</td>"),
                        containsString("<td>헤어살롱 봄</td>"),
                        containsString("<td>김민희</td>"),
                        containsString("<td>수원시 팔달구 1 2층</td>"),
                        containsString("OO 염모제 / 7N"),
                        containsString("<td>100g</td>"),
                        containsString("<td>개</td>"),
                        containsString(">1,234</td>"),
                        containsString(">9,000</td>"),
                        containsString(">11,106,000</td>"),
                        containsString(">10,096,364</td>"),
                        containsString(">1,009,636</td>"),
                        containsString("₩ 11,106,000"),
                        containsString("오후 납품"),
                        containsString("인수자"),
                        containsString("id=\"btn-print\""),
                        containsString("id=\"copy-supplier\""),
                        containsString("src=\"/js/sales/statement.js\""),
                        not(containsString("(설정 필요)")),
                        not(containsString("class=\"sidebar\"")))));
        verify(customerQueryService).findForStatement(3L, 11L, "SO-20261208-0007");
    }

    @Test
    @DisplayName("명세서: 회사 정보 미설정 → 공급자 칸 '(설정 필요)' + 화면 안내(application.yml, 인쇄 안 됨), 거래처가 없으면 판매의 상호만")
    void statementWithoutCompanyAndCustomer() throws Exception {
        given(salesOrderQueryService.detail(7L)).willReturn(order(SalesOrderStatus.CONFIRMED));
        given(customerQueryService.findForStatement(anyLong(), anyLong(), anyString())).willReturn(Optional.empty());

        mockMvc.perform(get("/sales-orders/7/statement").with(authentication(as(UserRole.ADMIN))))
                .andExpect(status().isOk())
                .andExpect(content().string(allOf(
                        containsString("<td>(설정 필요)</td>"),
                        matchesPattern("(?s).*class=\"alert alert-warning statement-notice no-print\".*application.yml 의 mirae.company.*"),
                        containsString("<td>헤어살롱 봄(판매)</td>"))));
    }

    @Test
    @DisplayName("명세서: 임시 저장·취소 건은 인쇄하지 않고 안내만 (명세서·인쇄 버튼 없음, 거래처 정보도 조회하지 않음)")
    void statementNotPrintable() throws Exception {
        given(salesOrderQueryService.detail(7L)).willReturn(order(SalesOrderStatus.DRAFT));
        given(salesOrderQueryService.detail(8L)).willReturn(order(SalesOrderStatus.CANCELED));

        mockMvc.perform(get("/sales-orders/7/statement").with(authentication(as(UserRole.USER))))
                .andExpect(status().isOk())
                .andExpect(content().string(allOf(
                        containsString("임시 저장 판매는 확정한 뒤에 거래명세서를 인쇄할 수 있습니다."),
                        not(containsString("statement-sheet")),
                        not(containsString("id=\"btn-print\"")),
                        containsString("href=\"/sales-orders/7\""))));
        mockMvc.perform(get("/sales-orders/8/statement").with(authentication(as(UserRole.USER))))
                .andExpect(status().isOk())
                .andExpect(content().string(allOf(
                        containsString("취소된 판매는 거래명세서를 인쇄할 수 없습니다."),
                        not(containsString("statement-sheet")))));
        verify(customerQueryService, never()).findForStatement(anyLong(), anyLong(), anyString());
    }

    @Test
    @DisplayName("명세서: 없는 판매 → 404 (공통 오류 화면), 숫자 아닌 ID → 404")
    void statementNotFound() throws Exception {
        given(salesOrderQueryService.detail(99L)).willThrow(new BusinessException(ErrorCode.SALES_ORDER_NOT_FOUND));

        mockMvc.perform(get("/sales-orders/99/statement").with(authentication(as(UserRole.USER))))
                .andExpect(status().isNotFound());
        mockMvc.perform(get("/sales-orders/abc/statement").with(authentication(as(UserRole.USER))))
                .andExpect(status().isNotFound());
    }

    @Test
    @WithMockUser(roles = "USER")
    @DisplayName("상세 화면: [명세서 인쇄] 링크(새 탭, 처음엔 숨김 — 확정 건만 JS 가 보임)")
    void detailHasStatementLink() throws Exception {
        mockMvc.perform(get("/sales-orders/7"))
                .andExpect(content().string(matchesPattern(
                        "(?s).*<a[^>]*id=\"btn-statement\"[^>]*href=\"/sales-orders/7/statement\"[^>]*target=\"_blank\"[^>]*rel=\"noopener\"[^>]*hidden.*")));
    }

    /** 확정·임시 저장·취소 판매 (금액: 1,234개 × 9,000 = 11,106,000 → 공급가액 10,096,364 + 세액 1,009,636) */
    private static SalesOrderResponse order(SalesOrderStatus status) {
        OffsetDateTime t = OffsetDateTime.parse("2026-12-08T01:00:00Z");
        SalesOrderItemResponse item = new SalesOrderItemResponse(1, 22L, "CLR-0001-02", "OO 염모제", "7N", "100g", "EA", 1234,
                new BigDecimal("9000"), new BigDecimal("9000"), new BigDecimal("11106000"));
        return new SalesOrderResponse(7L, "SO-20261208-0007", status, 11L, "C-0011", "헤어살롱 봄(판매)",
                LocalDate.of(2026, 12, 8), new BigDecimal("11106000"), new BigDecimal("10096364"), new BigDecimal("1009636"),
                "오후 납품", t, "관리자", t, status == SalesOrderStatus.DRAFT ? null : t, null, null, null, null, List.of(item));
    }

    private static UsernamePasswordAuthenticationToken as(UserRole role) {
        LoginUser user = new LoginUser(3L, "테스트", role);
        return UsernamePasswordAuthenticationToken.authenticated(user, null, user.authorities());
    }
}
