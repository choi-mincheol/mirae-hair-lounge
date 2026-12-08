package com.hairlounge.mirae.domain.inventory.api;

import com.hairlounge.mirae.domain.auth.service.AuthCookieWriter;
import com.hairlounge.mirae.domain.auth.service.AuthSessionService;
import com.hairlounge.mirae.domain.inventory.dto.InventoryResponse;
import com.hairlounge.mirae.domain.inventory.service.InventoryQueryService;
import com.hairlounge.mirae.domain.product.domain.ProductUnit;
import com.hairlounge.mirae.domain.product.domain.SkuStatus;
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
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;

import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * {@link InventoryApiController} 테스트 — 재고 현황 목록·상세, 권한, 입력 검증. (T05-01)
 * ({@code @WebMvcTest} + 실제 SecurityConfig — 서비스는 Mock)
 */
@WebMvcTest(InventoryApiController.class)
@Import({SecurityConfig.class, AuthConfig.class, AuthCookieWriter.class})
class InventoryApiControllerTest {

    private static final OffsetDateTime T = OffsetDateTime.of(2026, 12, 3, 10, 0, 0, 0, ZoneOffset.ofHours(9));

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private InventoryQueryService queryService;
    @MockitoBean
    private AuthSessionService authSessionService;

    @Test
    @DisplayName("목록: 일반 사용자도 200, 조건·페이지·정렬을 서비스에 그대로, 옵션 단위 응답(현재고·안전재고·미달·최근 입고), 매입가 없음")
    void list() throws Exception {
        given(queryService.search(eq("염모"), eq(2L), eq(true), eq(new PageRequest(1, 10)), eq("quantity,asc")))
                .willReturn(PageResponse.of(List.of(row()), new PageRequest(1, 10), 11));

        mockMvc.perform(get("/api/v1/inventories").with(authentication(as(UserRole.USER)))
                        .param("keyword", "염모").param("categoryId", "2").param("belowSafety", "true")
                        .param("page", "1").param("size", "10").param("sort", "quantity,asc"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].skuId").value(22))
                .andExpect(jsonPath("$.content[0].skuCode").value("CLR-0001-02"))
                .andExpect(jsonPath("$.content[0].productName").value("OO 염모제"))
                .andExpect(jsonPath("$.content[0].optionName").value("7N"))
                .andExpect(jsonPath("$.content[0].unit").value("EA"))
                .andExpect(jsonPath("$.content[0].quantity").value(3))
                .andExpect(jsonPath("$.content[0].safetyStock").value(10))
                .andExpect(jsonPath("$.content[0].belowSafety").value(true))
                .andExpect(jsonPath("$.content[0].lastInboundAt").exists())
                .andExpect(jsonPath("$.content[0].skuStatus").value("ON_SALE"))
                .andExpect(jsonPath("$.content[0].salePrice").value(9000))
                .andExpect(jsonPath("$.content[0].purchasePrice").doesNotExist())
                .andExpect(jsonPath("$.totalElements").value(11))
                .andExpect(jsonPath("$.totalPages").value(2));
    }

    @Test
    @DisplayName("목록: 조건을 안 주면 미달 필터 false·0페이지·기본 크기 20·정렬 없음(서비스 기본)")
    void listDefaults() throws Exception {
        given(queryService.search(isNull(), isNull(), eq(false), eq(new PageRequest(0, PageRequest.DEFAULT_SIZE)), isNull()))
                .willReturn(PageResponse.of(List.of(), new PageRequest(0, PageRequest.DEFAULT_SIZE), 0));

        mockMvc.perform(get("/api/v1/inventories").with(authentication(as(UserRole.USER))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content").isEmpty())
                .andExpect(jsonPath("$.totalElements").value(0));
    }

    @Test
    @DisplayName("목록 입력 오류 400: size 101, page -1, 검색어 51자, 미달 필터가 참/거짓이 아님, 카테고리가 숫자가 아님 — 서비스 호출 안 함")
    void listInvalidParams() throws Exception {
        mockMvc.perform(get("/api/v1/inventories").with(authentication(as(UserRole.USER))).param("size", "101"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_INPUT"));
        mockMvc.perform(get("/api/v1/inventories").with(authentication(as(UserRole.USER))).param("page", "-1"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/v1/inventories").with(authentication(as(UserRole.USER))).param("keyword", "가".repeat(51)))
                .andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/v1/inventories").with(authentication(as(UserRole.USER))).param("belowSafety", "maybe"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/v1/inventories").with(authentication(as(UserRole.USER))).param("categoryId", "abc"))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(queryService);
    }

    @Test
    @DisplayName("목록: 서비스가 정렬 값을 거부하면 400 INVALID_INPUT (ProblemDetail)")
    void listInvalidSort() throws Exception {
        given(queryService.search(isNull(), isNull(), eq(false), eq(new PageRequest(0, PageRequest.DEFAULT_SIZE)), eq("purchasePrice")))
                .willThrow(new BusinessException(ErrorCode.INVALID_INPUT));

        mockMvc.perform(get("/api/v1/inventories").with(authentication(as(UserRole.USER))).param("sort", "purchasePrice"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_INPUT"));
    }

    @Test
    @DisplayName("상세: 200 옵션 하나의 재고 / 없거나 삭제된 옵션 404 INVENTORY_NOT_FOUND / 숫자가 아닌 ID 400")
    void detail() throws Exception {
        given(queryService.detail(22L)).willReturn(row());
        given(queryService.detail(99L)).willThrow(new BusinessException(ErrorCode.INVENTORY_NOT_FOUND));

        mockMvc.perform(get("/api/v1/inventories/22").with(authentication(as(UserRole.USER))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.skuId").value(22))
                .andExpect(jsonPath("$.quantity").value(3));
        mockMvc.perform(get("/api/v1/inventories/99").with(authentication(as(UserRole.USER))))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("INVENTORY_NOT_FOUND"));
        mockMvc.perform(get("/api/v1/inventories/abc").with(authentication(as(UserRole.USER))))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("비로그인: 목록·상세 401 / 조회 전용 URL 에 등록 요청은 405 (입고·조정 API 는 T05-02)")
    void anonymousAndMethod() throws Exception {
        mockMvc.perform(get("/api/v1/inventories"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/v1/inventories/22"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(post("/api/v1/inventories").with(authentication(as(UserRole.ADMIN))).with(csrf()))
                .andExpect(status().isMethodNotAllowed());
        verifyNoInteractions(queryService);
    }

    private static InventoryResponse row() {
        return new InventoryResponse(22L, "CLR-0001-02", 1L, "CLR-0001", "OO 염모제", "7N", 2L, "염모제", ProductUnit.EA,
                3, 10, true, T, SkuStatus.ON_SALE, new java.math.BigDecimal("9000"));
    }

    private static UsernamePasswordAuthenticationToken as(UserRole role) {
        LoginUser user = new LoginUser(1L, "테스트", role, "sid", "jti", Instant.now().plusSeconds(600));
        return UsernamePasswordAuthenticationToken.authenticated(user, null, user.authorities());
    }
}
