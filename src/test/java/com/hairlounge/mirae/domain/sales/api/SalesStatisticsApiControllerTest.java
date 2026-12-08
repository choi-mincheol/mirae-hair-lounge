package com.hairlounge.mirae.domain.sales.api;

import com.hairlounge.mirae.domain.auth.service.AuthCookieWriter;
import com.hairlounge.mirae.domain.auth.service.AuthSessionService;
import com.hairlounge.mirae.domain.sales.dto.SalesStatisticsResponse;
import com.hairlounge.mirae.domain.sales.service.SalesStatisticsQueryService;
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
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * {@link SalesStatisticsApiController} 테스트 — 매출 통계 조회, 권한, 입력 오류. (T07-01)
 * ({@code @WebMvcTest} + 실제 SecurityConfig — 서비스는 Mock)
 */
@WebMvcTest(SalesStatisticsApiController.class)
@Import({SecurityConfig.class, AuthConfig.class, AuthCookieWriter.class})
class SalesStatisticsApiControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private SalesStatisticsQueryService queryService;
    @MockitoBean
    private AuthSessionService authSessionService;

    @Test
    @DisplayName("조회: 일반 사용자도 200, 기간·groupBy·limit 을 서비스에 그대로, 응답은 [{key, label, amount, count}] 배열")
    void statistics() throws Exception {
        given(queryService.statistics(LocalDate.of(2026, 11, 1), LocalDate.of(2026, 11, 30), "product", 3))
                .willReturn(List.of(new SalesStatisticsResponse("CLR-0001", "OO 염모제", new BigDecimal("120000"), 4)));

        mockMvc.perform(get("/api/v1/sales-statistics")
                        .param("from", "2026-11-01").param("to", "2026-11-30").param("groupBy", "product").param("limit", "3")
                        .with(authentication(as(UserRole.USER))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].key").value("CLR-0001"))
                .andExpect(jsonPath("$[0].label").value("OO 염모제"))
                .andExpect(jsonPath("$[0].amount").value(120000))
                .andExpect(jsonPath("$[0].count").value(4))
                .andExpect(jsonPath("$.length()").value(1));
    }

    @Test
    @DisplayName("조회: 파라미터 없이 부르면 모두 null 로 서비스에 (기본값은 서비스가 정한다), 일별 라벨은 null 그대로")
    void noParams() throws Exception {
        given(queryService.statistics(isNull(), isNull(), isNull(), isNull()))
                .willReturn(List.of(new SalesStatisticsResponse("2026-12-01", null, BigDecimal.ZERO, 0)));

        mockMvc.perform(get("/api/v1/sales-statistics").with(authentication(as(UserRole.USER))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].key").value("2026-12-01"))
                .andExpect(jsonPath("$[0].amount").value(0));
    }

    @Test
    @DisplayName("400: 서비스의 입력 오류(1년 초과·허용 외 groupBy)는 ProblemDetail INVALID_INPUT + 필드 오류")
    void invalidFromService() throws Exception {
        given(queryService.statistics(any(), any(), any(), any()))
                .willThrow(new BusinessException(ErrorCode.INVALID_INPUT, null,
                        List.of(new FieldErrorDetail("groupBy", "groupBy 는 day, product, customer 중 하나여야 합니다."))));

        mockMvc.perform(get("/api/v1/sales-statistics").param("groupBy", "week").with(authentication(as(UserRole.USER))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_INPUT"))
                .andExpect(jsonPath("$.errors[0].field").value("groupBy"));
    }

    @Test
    @DisplayName("400: 날짜·숫자 형식이 틀리면 서비스를 부르지 않는다")
    void badFormat() throws Exception {
        mockMvc.perform(get("/api/v1/sales-statistics").param("from", "2026/11/01").param("to", "2026-11-30")
                        .with(authentication(as(UserRole.USER))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_INPUT"));
        mockMvc.perform(get("/api/v1/sales-statistics").param("limit", "abc").with(authentication(as(UserRole.USER))))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(queryService);
    }

    @Test
    @DisplayName("비로그인: 401")
    void anonymous() throws Exception {
        mockMvc.perform(get("/api/v1/sales-statistics"))
                .andExpect(status().isUnauthorized());
        verifyNoInteractions(queryService);
    }

    private static UsernamePasswordAuthenticationToken as(UserRole role) {
        LoginUser user = new LoginUser(1L, "테스트", role, "sid", "jti", Instant.now().plusSeconds(600));
        return UsernamePasswordAuthenticationToken.authenticated(user, null, user.authorities());
    }
}
