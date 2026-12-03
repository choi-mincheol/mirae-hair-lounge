package com.hairlounge.mirae.domain.product.api;

import com.hairlounge.mirae.domain.auth.service.AuthCookieWriter;
import com.hairlounge.mirae.domain.auth.service.AuthSessionService;
import com.hairlounge.mirae.domain.product.domain.ProductUnit;
import com.hairlounge.mirae.domain.product.domain.SkuStatus;
import com.hairlounge.mirae.domain.product.dto.ProductCreateRequest;
import com.hairlounge.mirae.domain.product.dto.ProductResponse;
import com.hairlounge.mirae.domain.product.dto.ProductUpdateRequest;
import com.hairlounge.mirae.domain.product.dto.SkuCreateRequest;
import com.hairlounge.mirae.domain.product.dto.SkuResponse;
import com.hairlounge.mirae.domain.product.dto.SkuStatusRequest;
import com.hairlounge.mirae.domain.product.dto.SkuUpdateRequest;
import com.hairlounge.mirae.domain.product.service.ProductCommandService;
import com.hairlounge.mirae.domain.product.service.ProductQueryService;
import com.hairlounge.mirae.domain.product.service.ProductSkuCreated;
import com.hairlounge.mirae.domain.user.domain.UserRole;
import com.hairlounge.mirae.global.common.PageRequest;
import com.hairlounge.mirae.global.common.PageResponse;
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
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;

import static org.hamcrest.Matchers.hasItem;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.willThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * {@link ProductApiController} 테스트 — 목록·상세·등록(T03-02), 수정·판매상태·삭제·옵션(T03-03), 권한, 입력 검증, 매입가 노출.
 * ({@code @WebMvcTest} + 실제 SecurityConfig — 서비스는 Mock)
 */
@WebMvcTest(ProductApiController.class)
@Import({SecurityConfig.class, AuthConfig.class, AuthCookieWriter.class})
class ProductApiControllerTest {

    private static final OffsetDateTime T = OffsetDateTime.of(2026, 12, 3, 10, 0, 0, 0, ZoneOffset.ofHours(9));
    private static final String SKU = "{\"optionName\":\"6N\",\"purchasePrice\":6000,\"salePrice\":9000,\"safetyStock\":5}";
    private static final String CREATE_BODY = "{\"categoryId\":2,\"productName\":\"OO 염모제\",\"brand\":\"OO\",\"spec\":\"80g\","
            + "\"unit\":\"EA\",\"skus\":[" + SKU + "]}";
    private static final String UPDATE_BODY = "{\"categoryId\":2,\"productName\":\"새 이름\",\"spec\":\"1L\",\"unit\":\"BOX\"}";
    private static final String SKU_UPDATE_BODY =
            "{\"optionName\":\"7N\",\"purchasePrice\":6500,\"salePrice\":9900,\"safetyStock\":3,\"sortOrder\":8}";
    private static final String STOP = "{\"status\":\"STOPPED\"}";

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private ProductQueryService queryService;
    @MockitoBean
    private ProductCommandService commandService;
    @MockitoBean
    private AuthSessionService authSessionService;

    // ===== 조회 =====

    @Test
    @DisplayName("목록: 공통 페이지 응답 + 옵션 포함, 조건·페이지·정렬을 서비스에 그대로, 관리자는 매입가 표시 요청(true)")
    void listForAdmin() throws Exception {
        given(queryService.search(eq("7N"), eq(2L), eq(SkuStatus.ON_SALE), eq(new PageRequest(1, 10)), eq("productName,desc"), eq(true)))
                .willReturn(PageResponse.of(List.of(product(new BigDecimal("6000"))), new PageRequest(1, 10), 11));

        mockMvc.perform(get("/api/v1/products").with(authentication(as(UserRole.ADMIN)))
                        .param("keyword", "7N").param("categoryId", "2").param("status", "ON_SALE")
                        .param("page", "1").param("size", "10").param("sort", "productName,desc"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].productCode").value("CLR-0001"))
                .andExpect(jsonPath("$.content[0].categoryName").value("염모제"))
                .andExpect(jsonPath("$.content[0].unit").value("EA"))
                .andExpect(jsonPath("$.content[0].skus[0].skuCode").value("CLR-0001-01"))
                .andExpect(jsonPath("$.content[0].skus[0].purchasePrice").value(6000))
                .andExpect(jsonPath("$.content[0].skus[0].status").value("ON_SALE"))
                .andExpect(jsonPath("$.totalElements").value(11))
                .andExpect(jsonPath("$.totalPages").value(2));
    }

    @Test
    @DisplayName("일반 사용자: 조회 200 이지만 매입가 표시 요청은 false, 응답에 purchasePrice 필드 자체가 없다 (시나리오 6)")
    void listForUserHidesPurchasePrice() throws Exception {
        given(queryService.search(isNull(), isNull(), isNull(), eq(new PageRequest(0, 20)), isNull(), eq(false)))
                .willReturn(PageResponse.of(List.of(product(null)), new PageRequest(0, 20), 1));
        given(queryService.detail(15L, false)).willReturn(product(null));

        mockMvc.perform(get("/api/v1/products").with(authentication(as(UserRole.USER))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].skus[0].salePrice").value(9000))
                .andExpect(jsonPath("$.content[0].skus[0].purchasePrice").doesNotExist());
        mockMvc.perform(get("/api/v1/products/15").with(authentication(as(UserRole.USER))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.skus[0].purchasePrice").doesNotExist());
    }

    @Test
    @DisplayName("목록 입력 오류 400: 없는 상태 값, size 101, page -1, 검색어 51자 — 서비스 호출 안 함")
    void listValidation() throws Exception {
        String[][] params = {{"status", "SOLD"}, {"size", "101"}, {"page", "-1"}, {"keyword", "가".repeat(51)}, {"categoryId", "x"}};
        for (String[] p : params) {
            mockMvc.perform(get("/api/v1/products").param(p[0], p[1]).with(authentication(as(UserRole.USER))))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("INVALID_INPUT"));
        }
        verifyNoInteractions(queryService);
    }

    @Test
    @DisplayName("상세: 없는 상품 404 PRODUCT_NOT_FOUND / 비로그인 401")
    void detailMissingAndAnonymous() throws Exception {
        given(queryService.detail(eq(99L), anyBoolean())).willThrow(new BusinessException(ErrorCode.PRODUCT_NOT_FOUND));

        mockMvc.perform(get("/api/v1/products/99").with(authentication(as(UserRole.ADMIN))))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("PRODUCT_NOT_FOUND"));
        mockMvc.perform(get("/api/v1/products")).andExpect(status().isUnauthorized());
    }

    // ===== 등록 =====

    @Test
    @DisplayName("등록: 201 + Location + 상세, 등록자 = 로그인한 관리자, 요청 값을 그대로 전달 (시나리오 1)")
    void create() throws Exception {
        given(commandService.create(eq(1L), any())).willReturn(product(new BigDecimal("6000")));

        mockMvc.perform(post("/api/v1/products").with(csrf()).with(authentication(as(UserRole.ADMIN)))
                        .contentType(MediaType.APPLICATION_JSON).content(CREATE_BODY))
                .andExpect(status().isCreated())
                .andExpect(header().string(HttpHeaders.LOCATION, "/api/v1/products/15"))
                .andExpect(jsonPath("$.productCode").value("CLR-0001"));
        verify(commandService).create(1L, new ProductCreateRequest(null, 2L, "OO 염모제", "OO", "80g", ProductUnit.EA, null,
                List.of(new SkuCreateRequest(null, "6N", new BigDecimal("6000"), new BigDecimal("9000"), 5))));
    }

    @Test
    @DisplayName("등록 입력 오류 400 + errors[].field — 음수 판매가(skus[0].salePrice, 시나리오 5)·소수 가격·빈 상품명·카테고리 없음·잘못된 코드·옵션 0개·안전재고 초과 — 서비스 호출 안 함")
    void createValidation() throws Exception {
        String[][] cases = {
                {body("\"categoryId\":2,\"productName\":\"A\",\"unit\":\"EA\"", "{\"salePrice\":-1}"), "skus[0].salePrice"},
                {body("\"categoryId\":2,\"productName\":\"A\",\"unit\":\"EA\"", "{\"salePrice\":100.5}"), "skus[0].salePrice"},
                {body("\"categoryId\":2,\"productName\":\"A\",\"unit\":\"EA\"", "{}"), "skus[0].salePrice"},
                {body("\"categoryId\":2,\"productName\":\"A\",\"unit\":\"EA\"", "{\"salePrice\":1,\"purchasePrice\":-5}"), "skus[0].purchasePrice"},
                {body("\"categoryId\":2,\"productName\":\"A\",\"unit\":\"EA\"", "{\"salePrice\":1,\"safetyStock\":100000}"), "skus[0].safetyStock"},
                {body("\"categoryId\":2,\"productName\":\"A\",\"unit\":\"EA\"", "{\"salePrice\":1,\"skuCode\":\"ab\"}"), "skus[0].skuCode"},
                {body("\"categoryId\":2,\"productName\":\"A\",\"unit\":\"EA\"", "{\"salePrice\":1,\"optionName\":\"" + "가".repeat(51) + "\"}"), "skus[0].optionName"},
                {body("\"categoryId\":2,\"productName\":\" \",\"unit\":\"EA\"", SKU), "productName"},
                {body("\"productName\":\"A\",\"unit\":\"EA\"", SKU), "categoryId"},
                {body("\"categoryId\":2,\"productName\":\"A\"", SKU), "unit"},
                {body("\"productCode\":\"clr-1\",\"categoryId\":2,\"productName\":\"A\",\"unit\":\"EA\"", SKU), "productCode"},
                {"{\"categoryId\":2,\"productName\":\"A\",\"unit\":\"EA\",\"skus\":[]}", "skus"},
                {"{\"categoryId\":2,\"productName\":\"A\",\"unit\":\"EA\"}", "skus"},
        };
        for (String[] c : cases) {
            mockMvc.perform(post("/api/v1/products").with(csrf()).with(authentication(as(UserRole.ADMIN)))
                            .contentType(MediaType.APPLICATION_JSON).content(c[0]))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("INVALID_INPUT"))
                    .andExpect(jsonPath("$.errors[*].field", hasItem(c[1])));
        }
        verifyNoInteractions(commandService);
    }

    @Test
    @DisplayName("등록: 없는 단위 값(KG)은 400 / 코드 중복 409 PRODUCT_CODE_DUPLICATED / 카테고리 없음 404")
    void createErrors() throws Exception {
        mockMvc.perform(post("/api/v1/products").with(csrf()).with(authentication(as(UserRole.ADMIN)))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body("\"categoryId\":2,\"productName\":\"A\",\"unit\":\"KG\"", SKU)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_INPUT"));
        given(commandService.create(eq(1L), any()))
                .willThrow(new BusinessException(ErrorCode.PRODUCT_CODE_DUPLICATED))
                .willThrow(new BusinessException(ErrorCode.CATEGORY_NOT_FOUND));
        mockMvc.perform(post("/api/v1/products").with(csrf()).with(authentication(as(UserRole.ADMIN)))
                        .contentType(MediaType.APPLICATION_JSON).content(CREATE_BODY))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("PRODUCT_CODE_DUPLICATED"));
        mockMvc.perform(post("/api/v1/products").with(csrf()).with(authentication(as(UserRole.ADMIN)))
                        .contentType(MediaType.APPLICATION_JSON).content(CREATE_BODY))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("CATEGORY_NOT_FOUND"));
    }

    @Test
    @DisplayName("등록 권한: 일반 사용자 403 ACCESS_DENIED(시나리오 2), 비로그인 401, CSRF 없음 403 — 서비스 호출 안 함")
    void createRequiresAdmin() throws Exception {
        mockMvc.perform(post("/api/v1/products").with(csrf()).with(authentication(as(UserRole.USER)))
                        .contentType(MediaType.APPLICATION_JSON).content(CREATE_BODY))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("ACCESS_DENIED"));
        mockMvc.perform(post("/api/v1/products").with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content(CREATE_BODY)).andExpect(status().isUnauthorized());
        mockMvc.perform(post("/api/v1/products").with(authentication(as(UserRole.ADMIN)))
                .contentType(MediaType.APPLICATION_JSON).content(CREATE_BODY)).andExpect(status().isForbidden());
        verifyNoInteractions(commandService);
    }

    // ===== 수정 · 판매상태 · 삭제 (T03-03) =====

    @Test
    @DisplayName("상품 수정 200 + 상세 / 판매중지 200 / 삭제 204 본문 없음 — 수정자 = 로그인한 관리자, 요청 값 그대로")
    void updateStatusDelete() throws Exception {
        given(commandService.update(eq(1L), eq(15L), any())).willReturn(product(BigDecimal.ONE));
        given(commandService.changeStatus(eq(1L), eq(15L), any())).willReturn(product(BigDecimal.ONE));

        mockMvc.perform(put("/api/v1/products/15").with(csrf()).with(authentication(as(UserRole.ADMIN)))
                        .contentType(MediaType.APPLICATION_JSON).content(UPDATE_BODY))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.productId").value(15));
        mockMvc.perform(patch("/api/v1/products/15").with(csrf()).with(authentication(as(UserRole.ADMIN)))
                        .contentType(MediaType.APPLICATION_JSON).content(STOP))
                .andExpect(status().isOk());
        mockMvc.perform(delete("/api/v1/products/15").with(csrf()).with(authentication(as(UserRole.ADMIN))))
                .andExpect(status().isNoContent())
                .andExpect(content().string(""));

        verify(commandService).update(1L, 15L, new ProductUpdateRequest(2L, "새 이름", null, "1L", ProductUnit.BOX, null));
        verify(commandService).changeStatus(1L, 15L, new SkuStatusRequest(SkuStatus.STOPPED));
        verify(commandService).delete(1L, 15L);
    }

    @Test
    @DisplayName("옵션 추가 201 + Location(새 옵션) + 상품 상세 / 옵션 수정 200 / 판매재개 200 / 옵션 삭제 204")
    void skuEndpoints() throws Exception {
        given(commandService.addSku(eq(1L), eq(15L), any())).willReturn(new ProductSkuCreated(77L, product(BigDecimal.ONE)));
        given(commandService.updateSku(eq(1L), eq(15L), eq(31L), any())).willReturn(product(BigDecimal.ONE));
        given(commandService.changeSkuStatus(eq(1L), eq(15L), eq(31L), any())).willReturn(product(BigDecimal.ONE));

        mockMvc.perform(post("/api/v1/products/15/skus").with(csrf()).with(authentication(as(UserRole.ADMIN)))
                        .contentType(MediaType.APPLICATION_JSON).content(SKU))
                .andExpect(status().isCreated())
                .andExpect(header().string(HttpHeaders.LOCATION, "/api/v1/products/15/skus/77"))
                .andExpect(jsonPath("$.productId").value(15));
        mockMvc.perform(put("/api/v1/products/15/skus/31").with(csrf()).with(authentication(as(UserRole.ADMIN)))
                        .contentType(MediaType.APPLICATION_JSON).content(SKU_UPDATE_BODY))
                .andExpect(status().isOk());
        mockMvc.perform(patch("/api/v1/products/15/skus/31").with(csrf()).with(authentication(as(UserRole.ADMIN)))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"ON_SALE\"}"))
                .andExpect(status().isOk());
        mockMvc.perform(delete("/api/v1/products/15/skus/31").with(csrf()).with(authentication(as(UserRole.ADMIN))))
                .andExpect(status().isNoContent());

        verify(commandService).addSku(1L, 15L, new SkuCreateRequest(null, "6N", new BigDecimal("6000"), new BigDecimal("9000"), 5));
        verify(commandService).updateSku(1L, 15L, 31L,
                new SkuUpdateRequest("7N", new BigDecimal("6500"), new BigDecimal("9900"), 3, 8));
        verify(commandService).changeSkuStatus(1L, 15L, 31L, new SkuStatusRequest(SkuStatus.ON_SALE));
        verify(commandService).deleteSku(1L, 15L, 31L);
    }

    @Test
    @DisplayName("수정·옵션 입력 오류 400 + errors[].field: 빈 상품명·단위 없음, 상태 없음·잘못된 상태, 옵션 판매가 음수·정렬 없음·매입가 없음 — 서비스 호출 안 함")
    void updateValidation() throws Exception {
        Object[][] cases = {
                {put("/api/v1/products/15"), "{\"categoryId\":2,\"productName\":\"\",\"unit\":\"EA\"}", "productName"},
                {put("/api/v1/products/15"), "{\"categoryId\":2,\"productName\":\"A\"}", "unit"},
                {patch("/api/v1/products/15"), "{}", "status"},
                {patch("/api/v1/products/15/skus/31"), "{}", "status"},
                {post("/api/v1/products/15/skus"), "{\"optionName\":\"8N\",\"salePrice\":-1}", "salePrice"},
                {put("/api/v1/products/15/skus/31"), "{\"purchasePrice\":1,\"salePrice\":1,\"safetyStock\":0}", "sortOrder"},
                {put("/api/v1/products/15/skus/31"), "{\"salePrice\":1,\"safetyStock\":0,\"sortOrder\":0}", "purchasePrice"},
        };
        for (Object[] c : cases) {
            mockMvc.perform(((org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder) c[0])
                            .with(csrf()).with(authentication(as(UserRole.ADMIN)))
                            .contentType(MediaType.APPLICATION_JSON).content((String) c[1]))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("INVALID_INPUT"))
                    .andExpect(jsonPath("$.errors[*].field", hasItem(c[2])));
        }
        mockMvc.perform(patch("/api/v1/products/15").with(csrf()).with(authentication(as(UserRole.ADMIN)))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"SOLD_OUT\"}"))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(commandService);
    }

    @Test
    @DisplayName("업무 오류 ProblemDetail: 마지막 옵션 삭제 409 PRODUCT_SKU_REQUIRED, 없는 옵션 404, 기본 옵션 이름 없음 409")
    void skuBusinessErrors() throws Exception {
        willThrow(new BusinessException(ErrorCode.PRODUCT_SKU_REQUIRED)).given(commandService).deleteSku(1L, 15L, 31L);
        given(commandService.changeSkuStatus(eq(1L), eq(15L), eq(99L), any()))
                .willThrow(new BusinessException(ErrorCode.PRODUCT_SKU_NOT_FOUND));
        given(commandService.addSku(eq(1L), eq(16L), any())).willThrow(new BusinessException(ErrorCode.PRODUCT_OPTION_NAME_REQUIRED));

        mockMvc.perform(delete("/api/v1/products/15/skus/31").with(csrf()).with(authentication(as(UserRole.ADMIN))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("PRODUCT_SKU_REQUIRED"));
        mockMvc.perform(patch("/api/v1/products/15/skus/99").with(csrf()).with(authentication(as(UserRole.ADMIN)))
                        .contentType(MediaType.APPLICATION_JSON).content(STOP))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("PRODUCT_SKU_NOT_FOUND"));
        mockMvc.perform(post("/api/v1/products/16/skus").with(csrf()).with(authentication(as(UserRole.ADMIN)))
                        .contentType(MediaType.APPLICATION_JSON).content(SKU))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("PRODUCT_OPTION_NAME_REQUIRED"));
    }

    @Test
    @DisplayName("변경 권한: 일반 사용자의 수정·판매상태·삭제·옵션 변경 모두 403 — 서비스 호출 안 함")
    void writesRequireAdmin() throws Exception {
        Object[][] writes = {
                {put("/api/v1/products/15"), UPDATE_BODY}, {patch("/api/v1/products/15"), STOP}, {delete("/api/v1/products/15"), null},
                {post("/api/v1/products/15/skus"), SKU}, {put("/api/v1/products/15/skus/31"), SKU_UPDATE_BODY},
                {patch("/api/v1/products/15/skus/31"), STOP}, {delete("/api/v1/products/15/skus/31"), null},
        };
        for (Object[] w : writes) {
            var request = ((org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder) w[0])
                    .with(csrf()).with(authentication(as(UserRole.USER)));
            if (w[1] != null) {
                request.contentType(MediaType.APPLICATION_JSON).content((String) w[1]);
            }
            mockMvc.perform(request).andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("ACCESS_DENIED"));
        }
        verifyNoInteractions(commandService);
    }

    // ===== 도우미 =====

    private static String body(String productFields, String sku) {
        return "{" + productFields + ",\"skus\":[" + sku + "]}";
    }

    private static ProductResponse product(BigDecimal purchasePrice) {
        SkuResponse sku = new SkuResponse(151L, "CLR-0001-01", "6N", purchasePrice, new BigDecimal("9000"), 5, SkuStatus.ON_SALE, 0);
        return new ProductResponse(15L, "CLR-0001", 2L, "CLR", "염모제", "OO 염모제", "OO", "80g", ProductUnit.EA, null, T, T,
                List.of(sku));
    }

    private static UsernamePasswordAuthenticationToken as(UserRole role) {
        LoginUser user = new LoginUser(1L, "테스트", role, "sid", "jti", Instant.now().plusSeconds(600));
        return UsernamePasswordAuthenticationToken.authenticated(user, null, user.authorities());
    }
}
