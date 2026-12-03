package com.hairlounge.mirae.domain.inventory.api;

import com.hairlounge.mirae.domain.auth.service.AuthCookieWriter;
import com.hairlounge.mirae.domain.auth.service.AuthSessionService;
import com.hairlounge.mirae.domain.inventory.domain.InventoryReasonCode;
import com.hairlounge.mirae.domain.inventory.domain.InventoryTxnType;
import com.hairlounge.mirae.domain.inventory.dto.InventoryTransactionRequest;
import com.hairlounge.mirae.domain.inventory.dto.InventoryTransactionResponse;
import com.hairlounge.mirae.domain.inventory.service.InventoryCommandService;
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
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Instant;

import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * {@link InventoryTransactionApiController} 테스트 — 입고·조정 등록, 조정 권한을 입력 검증보다 먼저(S-042), 입력 검증 형식. (T05-02)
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
    private AuthSessionService authSessionService;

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
