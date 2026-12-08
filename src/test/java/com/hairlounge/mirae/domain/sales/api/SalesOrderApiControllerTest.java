package com.hairlounge.mirae.domain.sales.api;

import com.hairlounge.mirae.domain.auth.service.AuthCookieWriter;
import com.hairlounge.mirae.domain.auth.service.AuthSessionService;
import com.hairlounge.mirae.domain.sales.domain.SalesOrderStatus;
import com.hairlounge.mirae.domain.sales.dto.SalesOrderCreateRequest;
import com.hairlounge.mirae.domain.sales.dto.SalesOrderItemResponse;
import com.hairlounge.mirae.domain.sales.dto.SalesOrderResponse;
import com.hairlounge.mirae.domain.sales.service.SalesOrderCommandService;
import com.hairlounge.mirae.domain.user.domain.UserRole;
import com.hairlounge.mirae.global.config.AuthConfig;
import com.hairlounge.mirae.global.config.SecurityConfig;
import com.hairlounge.mirae.global.error.BusinessException;
import com.hairlounge.mirae.global.error.ErrorCode;
import com.hairlounge.mirae.global.error.FieldErrorDetail;
import com.hairlounge.mirae.global.security.LoginUser;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * {@link SalesOrderApiController} 테스트 — 판매 등록 201 + Location, 입력 검증, 권한·CSRF, 업무 오류 형식 (T06-01).
 * ({@code @WebMvcTest} + 실제 SecurityConfig — 서비스는 Mock)
 */
@WebMvcTest(SalesOrderApiController.class)
@Import({SecurityConfig.class, AuthConfig.class, AuthCookieWriter.class})
class SalesOrderApiControllerTest {

    private static final String URL = "/api/v1/sales-orders";
    private static final String VALID_BODY = """
            {"customerId":3,"orderDate":"2026-12-08","memo":"오후 납품",
             "items":[{"skuId":15,"quantity":10,"unitPrice":null},{"skuId":22,"quantity":3,"unitPrice":85000}]}""";

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private SalesOrderCommandService commandService;
    @MockitoBean
    private AuthSessionService authSessionService;

    @Test
    @DisplayName("등록: 일반 사용자도 201 + Location /api/v1/sales-orders/{id} + 판매번호·상태·서버 계산 금액·품목, 등록자는 로그인 사용자")
    void create() throws Exception {
        given(commandService.create(eq(1L), any())).willReturn(created());

        mockMvc.perform(post(URL).with(csrf()).with(authentication(as(UserRole.USER)))
                        .contentType(MediaType.APPLICATION_JSON).content(VALID_BODY))
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", "/api/v1/sales-orders/101"))
                .andExpect(jsonPath("$.orderId").value(101))
                .andExpect(jsonPath("$.orderNo").value("SO-20261208-0003"))
                .andExpect(jsonPath("$.status").value("DRAFT"))
                .andExpect(jsonPath("$.customerCode").value("C-0003"))
                .andExpect(jsonPath("$.salonName").value("헤어살롱 봄"))
                .andExpect(jsonPath("$.orderDate").value("2026-12-08"))
                .andExpect(jsonPath("$.totalAmount").value(345000))
                .andExpect(jsonPath("$.supplyAmount").value(313636))
                .andExpect(jsonPath("$.vatAmount").value(31364))
                .andExpect(jsonPath("$.items[1].lineNo").value(2))
                .andExpect(jsonPath("$.items[1].basePrice").value(89000))
                .andExpect(jsonPath("$.items[1].unitPrice").value(85000))
                .andExpect(jsonPath("$.items[1].amount").value(255000));

        ArgumentCaptor<SalesOrderCreateRequest> request = ArgumentCaptor.forClass(SalesOrderCreateRequest.class);
        verify(commandService).create(eq(1L), request.capture());
        assertThat(request.getValue().customerId()).isEqualTo(3L);
        assertThat(request.getValue().orderDate()).isEqualTo(LocalDate.of(2026, 12, 8));
        assertThat(request.getValue().items()).hasSize(2);
        assertThat(request.getValue().items().get(0).unitPrice()).isNull();
        assertThat(request.getValue().items().get(1).unitPrice()).isEqualByComparingTo("85000");
    }

    @Test
    @DisplayName("입력 검증 400 INVALID_INPUT + errors[]: 거래처·판매일·품목 누락, 품목 0줄·101줄, 수량 0·100,000, 단가 음수·1억 초과·소수, 빈 품목 줄 — 서비스 호출 안 함")
    void validation() throws Exception {
        String[][] cases = {
                {"{\"orderDate\":\"2026-12-08\",\"items\":[{\"skuId\":15,\"quantity\":1}]}", "customerId"},
                {"{\"customerId\":3,\"items\":[{\"skuId\":15,\"quantity\":1}]}", "orderDate"},
                {"{\"customerId\":3,\"orderDate\":\"2026-12-08\"}", "items"},
                {"{\"customerId\":3,\"orderDate\":\"2026-12-08\",\"items\":[]}", "items"},
                {"{\"customerId\":3,\"orderDate\":\"2026-12-08\",\"items\":[{\"quantity\":1}]}", "items[0].skuId"},
                {"{\"customerId\":3,\"orderDate\":\"2026-12-08\",\"items\":[{\"skuId\":15,\"quantity\":0}]}", "items[0].quantity"},
                {"{\"customerId\":3,\"orderDate\":\"2026-12-08\",\"items\":[{\"skuId\":15,\"quantity\":100000}]}", "items[0].quantity"},
                {"{\"customerId\":3,\"orderDate\":\"2026-12-08\",\"items\":[{\"skuId\":15,\"quantity\":1,\"unitPrice\":-1}]}", "items[0].unitPrice"},
                {"{\"customerId\":3,\"orderDate\":\"2026-12-08\",\"items\":[{\"skuId\":15,\"quantity\":1,\"unitPrice\":100000001}]}", "items[0].unitPrice"},
                {"{\"customerId\":3,\"orderDate\":\"2026-12-08\",\"items\":[{\"skuId\":15,\"quantity\":1,\"unitPrice\":9000.5}]}", "items[0].unitPrice"},
                {"{\"customerId\":3,\"orderDate\":\"2026-12-08\",\"items\":[null]}", "items[0]"},
                {"{\"customerId\":3,\"orderDate\":\"2026-12-08\",\"memo\":\"" + "가".repeat(501) + "\",\"items\":[{\"skuId\":15,\"quantity\":1}]}", "memo"},
                {"{\"customerId\":3,\"orderDate\":\"2026-12-08\",\"items\":[" + "{\"skuId\":15,\"quantity\":1},".repeat(100)
                        + "{\"skuId\":15,\"quantity\":1}]}", "items"},
        };
        for (String[] c : cases) {
            mockMvc.perform(post(URL).with(csrf()).with(authentication(as(UserRole.USER)))
                            .contentType(MediaType.APPLICATION_JSON).content(c[0]))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("INVALID_INPUT"))
                    .andExpect(jsonPath("$.errors[0].field").value(c[1]));
        }
        mockMvc.perform(post(URL).with(csrf()).with(authentication(as(UserRole.USER)))
                        .contentType(MediaType.APPLICATION_JSON).content(VALID_BODY.replace("2026-12-08", "2026/12/08")))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(commandService);
    }

    @Test
    @DisplayName("업무 오류는 ProblemDetail 로 — 404 옵션 없음(errors 에 줄 위치), 409 비활성 거래처·판매중지 옵션")
    void businessErrors() throws Exception {
        given(commandService.create(anyLong(), any()))
                .willThrow(new BusinessException(ErrorCode.PRODUCT_SKU_NOT_FOUND, "판매할 수 없는 옵션이 있습니다. 품목을 확인해 주세요.",
                        List.of(new FieldErrorDetail("items[1].skuId", "없거나 삭제된 옵션입니다."))))
                .willThrow(new BusinessException(ErrorCode.CUSTOMER_INACTIVE))
                .willThrow(new BusinessException(ErrorCode.PRODUCT_SKU_STOPPED, null,
                        List.of(new FieldErrorDetail("items[0].skuId", "판매중지된 옵션입니다. (OLD-001-01)"))));

        mockMvc.perform(post(URL).with(csrf()).with(authentication(as(UserRole.USER))).contentType(MediaType.APPLICATION_JSON).content(VALID_BODY))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("PRODUCT_SKU_NOT_FOUND"))
                .andExpect(jsonPath("$.errors[0].field").value("items[1].skuId"));
        mockMvc.perform(post(URL).with(csrf()).with(authentication(as(UserRole.USER))).contentType(MediaType.APPLICATION_JSON).content(VALID_BODY))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CUSTOMER_INACTIVE"))
                .andExpect(jsonPath("$.type").value("/problems/customer-inactive"));
        mockMvc.perform(post(URL).with(csrf()).with(authentication(as(UserRole.USER))).contentType(MediaType.APPLICATION_JSON).content(VALID_BODY))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("PRODUCT_SKU_STOPPED"))
                .andExpect(jsonPath("$.errors[0].reason").value("판매중지된 옵션입니다. (OLD-001-01)"));
    }

    @Test
    @DisplayName("비로그인 401 / CSRF 토큰 없음 403 — 서비스 호출 안 함")
    void anonymousAndCsrf() throws Exception {
        mockMvc.perform(post(URL).with(csrf()).contentType(MediaType.APPLICATION_JSON).content(VALID_BODY))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(post(URL).with(authentication(as(UserRole.ADMIN))).contentType(MediaType.APPLICATION_JSON).content(VALID_BODY))
                .andExpect(status().isForbidden());
        verifyNoInteractions(commandService);
    }

    private static SalesOrderResponse created() {
        return new SalesOrderResponse(101L, "SO-20261208-0003", SalesOrderStatus.DRAFT, 3L, "C-0003", "헤어살롱 봄",
                LocalDate.of(2026, 12, 8), new BigDecimal("345000"), new BigDecimal("313636"), new BigDecimal("31364"), "오후 납품",
                List.of(new SalesOrderItemResponse(1, 15L, "DYE-001-01", "OO 염모제", "6N", "100ml", "BOTTLE", 10,
                                new BigDecimal("9000"), new BigDecimal("9000"), new BigDecimal("90000")),
                        new SalesOrderItemResponse(2, 22L, "SCI-001-01", "커트 가위", null, "6인치", "EA", 3,
                                new BigDecimal("89000"), new BigDecimal("85000"), new BigDecimal("255000"))));
    }

    private static UsernamePasswordAuthenticationToken as(UserRole role) {
        LoginUser user = new LoginUser(1L, "테스트", role, "sid", "jti", Instant.now().plusSeconds(600));
        return UsernamePasswordAuthenticationToken.authenticated(user, null, user.authorities());
    }
}
