package com.hairlounge.mirae.domain.inventory.api;

import com.hairlounge.mirae.domain.auth.service.AuthCookieWriter;
import com.hairlounge.mirae.domain.auth.service.AuthSessionService;
import com.hairlounge.mirae.domain.inventory.domain.InventoryReasonCode;
import com.hairlounge.mirae.domain.inventory.domain.InventoryRefType;
import com.hairlounge.mirae.domain.inventory.domain.InventoryTxnType;
import com.hairlounge.mirae.domain.inventory.dto.InventoryHistoryResponse;
import com.hairlounge.mirae.domain.inventory.dto.InventoryTransactionRequest;
import com.hairlounge.mirae.domain.inventory.dto.InventoryTransactionResponse;
import com.hairlounge.mirae.domain.inventory.service.InventoryCommandService;
import com.hairlounge.mirae.domain.inventory.service.InventoryHistoryQueryService;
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
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;

import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * {@link InventoryTransactionApiController} 테스트 — 입고·조정 등록, 조정 권한을 입력 검증보다 먼저(S-042), 입력 검증 형식 (T05-02),
 * 이력 목록·한 건 조회 (T05-03).
 * ({@code @WebMvcTest} + 실제 SecurityConfig — 서비스는 Mock)
 */
@WebMvcTest(InventoryTransactionApiController.class)
@Import({SecurityConfig.class, AuthConfig.class, AuthCookieWriter.class})
class InventoryTransactionApiControllerTest {

    private static final String URL = "/api/v1/inventory-transactions";

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private InventoryCommandService commandService;
    @MockitoBean
    private InventoryHistoryQueryService historyService;
    @MockitoBean
    private AuthSessionService authSessionService;

    // ===== 이력 조회 (T05-03) =====

    @Test
    @DisplayName("이력 목록: 일반 사용자도 200, 조건·기간(날짜)·페이지를 서비스에 그대로, 한 줄에 부호 붙은 수량·처리자 이름·삭제 표시, 매입가 없음")
    void historyList() throws Exception {
        given(historyService.search(eq("염모"), eq(22L), eq(InventoryTxnType.ADJUST_OUT), eq(LocalDate.of(2026, 12, 1)),
                eq(LocalDate.of(2026, 12, 3)), eq(new PageRequest(1, 10))))
                .willReturn(PageResponse.of(List.of(history()), new PageRequest(1, 10), 11));

        mockMvc.perform(get(URL).with(authentication(as(UserRole.USER)))
                        .param("keyword", "염모").param("skuId", "22").param("txnType", "ADJUST_OUT")
                        .param("from", "2026-12-01").param("to", "2026-12-03").param("page", "1").param("size", "10"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].txnId").value(901))
                .andExpect(jsonPath("$.content[0].skuCode").value("CLR-0001-02"))
                .andExpect(jsonPath("$.content[0].productName").value("OO 염모제"))
                .andExpect(jsonPath("$.content[0].optionName").value("7N"))
                .andExpect(jsonPath("$.content[0].txnType").value("ADJUST_OUT"))
                .andExpect(jsonPath("$.content[0].quantity").value(2))
                .andExpect(jsonPath("$.content[0].signedQuantity").value(-2))
                .andExpect(jsonPath("$.content[0].quantityAfter").value(8))
                .andExpect(jsonPath("$.content[0].reasonCode").value("DAMAGED"))
                .andExpect(jsonPath("$.content[0].createdByName").value("김미래"))
                .andExpect(jsonPath("$.content[0].skuDeleted").value(false))
                .andExpect(jsonPath("$.content[0].createdAt").exists())
                .andExpect(jsonPath("$.content[0].purchasePrice").doesNotExist())
                .andExpect(jsonPath("$.totalElements").value(11));
    }

    @Test
    @DisplayName("이력 목록: 조건을 안 주면 모두 null·0페이지·기본 크기 20")
    void historyDefaults() throws Exception {
        given(historyService.search(isNull(), isNull(), isNull(), isNull(), isNull(), eq(new PageRequest(0, PageRequest.DEFAULT_SIZE))))
                .willReturn(PageResponse.of(List.of(), new PageRequest(0, PageRequest.DEFAULT_SIZE), 0));

        mockMvc.perform(get(URL).with(authentication(as(UserRole.USER))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(0));
    }

    @Test
    @DisplayName("이력 목록 입력 오류 400: 검색어 51자 / 없는 유형 / 날짜 형식 / page 음수 / size 101 — 서비스 호출 안 함")
    void historyInvalidParams() throws Exception {
        String[][] cases = {{"keyword", "가".repeat(51)}, {"txnType", "STEAL"}, {"from", "2026-13-01"}, {"to", "2026/12/03"},
                {"page", "-1"}, {"size", "101"}};
        for (String[] c : cases) {
            mockMvc.perform(get(URL).param(c[0], c[1]).with(authentication(as(UserRole.USER))))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("INVALID_INPUT"));
        }
        verifyNoInteractions(historyService);
    }

    @Test
    @DisplayName("이력 한 건: 200 / 없으면 404 RESOURCE_NOT_FOUND / 숫자 아닌 ID 400 / 비로그인 401")
    void historyDetail() throws Exception {
        given(historyService.detail(901L)).willReturn(history());
        given(historyService.detail(9L)).willThrow(new BusinessException(ErrorCode.RESOURCE_NOT_FOUND, "요청한 재고 이력을 찾을 수 없습니다."));

        mockMvc.perform(get(URL + "/901").with(authentication(as(UserRole.USER))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.txnId").value(901))
                .andExpect(jsonPath("$.signedQuantity").value(-2));
        mockMvc.perform(get(URL + "/9").with(authentication(as(UserRole.USER))))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("RESOURCE_NOT_FOUND"))
                .andExpect(jsonPath("$.detail").value("요청한 재고 이력을 찾을 수 없습니다."));
        mockMvc.perform(get(URL + "/abc").with(authentication(as(UserRole.USER))))
                .andExpect(status().isBadRequest());
        mockMvc.perform(get(URL)).andExpect(status().isUnauthorized());
        mockMvc.perform(get(URL + "/901")).andExpect(status().isUnauthorized());
    }

    private static InventoryHistoryResponse history() {
        return new InventoryHistoryResponse(901L, OffsetDateTime.of(2026, 12, 3, 1, 0, 0, 0, ZoneOffset.UTC), 22L, "CLR-0001-02", 1L,
                "CLR-0001", "OO 염모제", "7N", false, InventoryTxnType.ADJUST_OUT, 2, 8, InventoryRefType.MANUAL, null,
                InventoryReasonCode.DAMAGED, null, "배송 중 파손", 7L, "김미래");
    }

    // ===== 입고·조정 등록 (T05-02) =====

    @Test
    @DisplayName("입고: 일반 사용자도 201 + Location + 결과 본문, 처리자 ID·관리자 여부(false)·요청을 서비스에 그대로 (시나리오 1)")
    void inbound() throws Exception {
        InventoryTransactionRequest request = new InventoryTransactionRequest(22L, InventoryTxnType.INBOUND, 20, null, "OO상사", "정기 입고");
        given(commandService.record(1L, false, request))
                .willReturn(new InventoryTransactionResponse(900L, 22L, InventoryTxnType.INBOUND, 20, 25));

        mockMvc.perform(post(URL).with(csrf()).with(authentication(as(UserRole.USER))).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"skuId\":22,\"txnType\":\"INBOUND\",\"quantity\":20,\"supplierName\":\"OO상사\",\"memo\":\"정기 입고\"}"))
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", "/api/v1/inventory-transactions/900"))
                .andExpect(jsonPath("$.txnId").value(900))
                .andExpect(jsonPath("$.skuId").value(22))
                .andExpect(jsonPath("$.txnType").value("INBOUND"))
                .andExpect(jsonPath("$.quantity").value(20))
                .andExpect(jsonPath("$.quantityAfter").value(25));
    }

    @Test
    @DisplayName("관리자 조정: 201, 서비스에 관리자 여부 true")
    void adminAdjust() throws Exception {
        InventoryTransactionRequest request = new InventoryTransactionRequest(22L, InventoryTxnType.ADJUST_OUT, 1, InventoryReasonCode.DAMAGED, null, null);
        given(commandService.record(1L, true, request))
                .willReturn(new InventoryTransactionResponse(901L, 22L, InventoryTxnType.ADJUST_OUT, 1, 24));

        mockMvc.perform(post(URL).with(csrf()).with(authentication(as(UserRole.ADMIN))).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"skuId\":22,\"txnType\":\"ADJUST_OUT\",\"quantity\":1,\"reasonCode\":\"DAMAGED\"}"))
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", "/api/v1/inventory-transactions/901"))
                .andExpect(jsonPath("$.quantityAfter").value(24));
    }

    @Test
    @DisplayName("일반 사용자의 조정 → 403 ACCESS_DENIED — 본문이 틀려도(수량 없음·0, 옵션 없음) 400 이 아니라 403 (권한 먼저, S-042 · 시나리오 2)")
    void userAdjustForbiddenBeforeValidation() throws Exception {
        String[] bodies = {
                "{\"skuId\":22,\"txnType\":\"ADJUST_OUT\",\"quantity\":1,\"reasonCode\":\"DAMAGED\"}",
                "{\"txnType\":\"ADJUST_IN\"}",
                "{\"skuId\":22,\"txnType\":\"ADJUST_OUT\",\"quantity\":0}",
        };
        for (String body : bodies) {
            mockMvc.perform(post(URL).with(csrf()).with(authentication(as(UserRole.USER))).contentType(MediaType.APPLICATION_JSON).content(body))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.code").value("ACCESS_DENIED"))
                    .andExpect(jsonPath("$.detail").value("재고 조정은 관리자만 할 수 있습니다."))
                    .andExpect(jsonPath("$.errors.length()").value(0));
        }
        verifyNoInteractions(commandService);
    }

    @Test
    @DisplayName("입력 형식 400 INVALID_INPUT + errors[](필드 이름순): 빈 본문 / 수량 0·100,000 / 매입처 101자·메모 501자 — 서비스 호출 안 함")
    void invalidInput() throws Exception {
        mockMvc.perform(post(URL).with(csrf()).with(authentication(as(UserRole.ADMIN))).contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_INPUT"))
                .andExpect(jsonPath("$.errors.length()").value(3))
                .andExpect(jsonPath("$.errors[0].field").value("quantity"))
                .andExpect(jsonPath("$.errors[1].field").value("skuId"))
                .andExpect(jsonPath("$.errors[2].field").value("txnType"))
                .andExpect(jsonPath("$.errors[2].reason").value("입고·조정 유형을 선택해 주세요."));

        expectField("{\"skuId\":22,\"txnType\":\"INBOUND\",\"quantity\":0}", "quantity", "수량은 1 이상이어야 합니다.");
        expectField("{\"skuId\":22,\"txnType\":\"INBOUND\",\"quantity\":100000}", "quantity", "수량은 99,999 이하여야 합니다.");
        expectField("{\"skuId\":22,\"txnType\":\"INBOUND\",\"quantity\":1,\"supplierName\":\"" + "가".repeat(101) + "\"}",
                "supplierName", "매입처명은 100자 이하로 입력해 주세요.");
        expectField("{\"skuId\":22,\"txnType\":\"INBOUND\",\"quantity\":1,\"memo\":\"" + "가".repeat(501) + "\"}",
                "memo", "메모는 500자 이하로 입력해 주세요.");
        // 정의되지 않은 유형 값은 본문 해석 단계에서 400 (형식 오류)
        mockMvc.perform(post(URL).with(csrf()).with(authentication(as(UserRole.ADMIN))).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"skuId\":22,\"txnType\":\"STEAL\",\"quantity\":1}"))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(commandService);
    }

    @Test
    @DisplayName("서비스 오류는 ProblemDetail 로: 판매 유형 400·옵션 없음 404·재고 부족 409(현재고 문구)")
    void serviceErrors() throws Exception {
        given(commandService.record(anyLong(), anyBoolean(), eq(new InventoryTransactionRequest(22L, InventoryTxnType.SALE_OUT, 1, null, null, null))))
                .willThrow(new BusinessException(ErrorCode.INVALID_INPUT));
        given(commandService.record(anyLong(), anyBoolean(), eq(new InventoryTransactionRequest(99L, InventoryTxnType.INBOUND, 1, null, null, null))))
                .willThrow(new BusinessException(ErrorCode.PRODUCT_SKU_NOT_FOUND));
        given(commandService.record(anyLong(), anyBoolean(), eq(new InventoryTransactionRequest(22L, InventoryTxnType.ADJUST_OUT, 9, InventoryReasonCode.LOST, null, null))))
                .willThrow(new BusinessException(ErrorCode.INSUFFICIENT_STOCK, "현재고(3개)보다 많이 줄일 수 없습니다. 재고를 확인해 주세요."));

        perform(UserRole.ADMIN, "{\"skuId\":22,\"txnType\":\"SALE_OUT\",\"quantity\":1}").andExpect(status().isBadRequest());
        perform(UserRole.USER, "{\"skuId\":99,\"txnType\":\"INBOUND\",\"quantity\":1}")
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("PRODUCT_SKU_NOT_FOUND"));
        perform(UserRole.ADMIN, "{\"skuId\":22,\"txnType\":\"ADJUST_OUT\",\"quantity\":9,\"reasonCode\":\"LOST\"}")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INSUFFICIENT_STOCK"))
                .andExpect(jsonPath("$.detail").value(containsString("현재고(3개)")));
    }

    @Test
    @DisplayName("비로그인 401 / CSRF 토큰 없음 403 — 서비스 호출 안 함")
    void anonymousAndCsrf() throws Exception {
        String body = "{\"skuId\":22,\"txnType\":\"INBOUND\",\"quantity\":1}";
        mockMvc.perform(post(URL).with(csrf()).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(post(URL).with(authentication(as(UserRole.ADMIN))).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isForbidden());
        verifyNoInteractions(commandService);
    }

    private org.springframework.test.web.servlet.ResultActions perform(UserRole role, String body) throws Exception {
        return mockMvc.perform(post(URL).with(csrf()).with(authentication(as(role))).contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private void expectField(String body, String field, String reason) throws Exception {
        perform(UserRole.ADMIN, body)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_INPUT"))
                .andExpect(jsonPath("$.errors.length()").value(1))
                .andExpect(jsonPath("$.errors[0].field").value(field))
                .andExpect(jsonPath("$.errors[0].reason").value(reason));
    }

    private static UsernamePasswordAuthenticationToken as(UserRole role) {
        LoginUser user = new LoginUser(1L, "테스트", role, "sid", "jti", Instant.now().plusSeconds(600));
        return UsernamePasswordAuthenticationToken.authenticated(user, null, user.authorities());
    }
}
