package com.hairlounge.mirae.domain.sales.api;

import com.hairlounge.mirae.domain.auth.service.AuthCookieWriter;
import com.hairlounge.mirae.domain.auth.service.AuthSessionService;
import com.hairlounge.mirae.domain.sales.dto.LastSalePriceResponse;
import com.hairlounge.mirae.domain.sales.service.SalesOrderQueryService;
import com.hairlounge.mirae.domain.user.domain.UserRole;
import com.hairlounge.mirae.global.config.AuthConfig;
import com.hairlounge.mirae.global.config.SecurityConfig;
import com.hairlounge.mirae.global.error.BusinessException;
import com.hairlounge.mirae.global.error.ErrorCode;
import com.hairlounge.mirae.global.error.FieldErrorDetail;
import com.hairlounge.mirae.global.security.LoginUser;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * {@link LastSalePriceApiController} 테스트 — 지난번 판매 단가 조회 (T09-07).
 * 반복 파라미터 전달, 응답 형식, 일반 사용자 허용, 입력 오류·거래처 없음, 비로그인 401.
 * ({@code @WebMvcTest} + 실제 SecurityConfig — 서비스는 Mock)
 */
@WebMvcTest(LastSalePriceApiController.class)
@Import({SecurityConfig.class, AuthConfig.class, AuthCookieWriter.class})
class LastSalePriceApiControllerTest {

    private static final String URL = "/api/v1/customers/3/last-sale-prices";

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private SalesOrderQueryService queryService;
    @MockitoBean
    private AuthSessionService authSessionService;

    @Test
    @DisplayName("조회: 일반 사용자도 200 — 옵션 ID 반복 파라미터를 목록으로 넘기고 [{skuId, unitPrice, orderDate, orderNo}] 를 돌려준다")
    void lastPrices() throws Exception {
        given(queryService.lastPrices(3L, List.of(11L, 12L))).willReturn(List.of(
                new LastSalePriceResponse(11L, new BigDecimal("8000"), LocalDate.of(2026, 11, 1), "SO-20261101-0001")));

        mockMvc.perform(get(URL).param("skuIds", "11", "12").with(authentication(as(UserRole.USER))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].skuId").value(11))
                .andExpect(jsonPath("$[0].unitPrice").value(8000))
                .andExpect(jsonPath("$[0].orderDate").value("2026-11-01"))
                .andExpect(jsonPath("$[0].orderNo").value("SO-20261101-0001"));
        verify(queryService).lastPrices(3L, List.of(11L, 12L));
    }

    @Test
    @DisplayName("입력: 옵션이 없으면 서비스가 400 skuIds (null 로 넘김), 숫자가 아닌 옵션·거래처 ID 는 400 (서비스 호출 없음)")
    void invalidInput() throws Exception {
        given(queryService.lastPrices(eq(3L), isNull())).willThrow(new BusinessException(ErrorCode.INVALID_INPUT, null,
                List.of(new FieldErrorDetail("skuIds", "옵션은 1 ~ 100개까지 조회할 수 있습니다."))));
        mockMvc.perform(get(URL).with(authentication(as(UserRole.USER))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_INPUT"))
                .andExpect(jsonPath("$.errors[0].field").value("skuIds"));

        mockMvc.perform(get(URL).param("skuIds", "abc").with(authentication(as(UserRole.USER))))
                .andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/v1/customers/abc/last-sale-prices").param("skuIds", "1").with(authentication(as(UserRole.USER))))
                .andExpect(status().isBadRequest());
        verify(queryService).lastPrices(eq(3L), isNull());
    }

    @Test
    @DisplayName("거래처 없음·삭제 → 404 CUSTOMER_NOT_FOUND (ProblemDetail)")
    void customerNotFound() throws Exception {
        given(queryService.lastPrices(eq(9L), any())).willThrow(new BusinessException(ErrorCode.CUSTOMER_NOT_FOUND));

        mockMvc.perform(get("/api/v1/customers/9/last-sale-prices").param("skuIds", "1").with(authentication(as(UserRole.ADMIN))))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("CUSTOMER_NOT_FOUND"));
    }

    @Test
    @DisplayName("비로그인 → 401 (서비스 호출 없음)")
    void anonymous() throws Exception {
        mockMvc.perform(get(URL).param("skuIds", "1")).andExpect(status().isUnauthorized());
        verifyNoInteractions(queryService);
    }

    private static UsernamePasswordAuthenticationToken as(UserRole role) {
        LoginUser user = new LoginUser(1L, "테스트", role, "sid", "jti", Instant.now().plusSeconds(600));
        return UsernamePasswordAuthenticationToken.authenticated(user, null, user.authorities());
    }
}
