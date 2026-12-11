package com.hairlounge.mirae.domain.sales.api;

import com.hairlounge.mirae.domain.auth.service.AuthCookieWriter;
import com.hairlounge.mirae.domain.auth.service.AuthSessionService;
import com.hairlounge.mirae.domain.sales.dto.RepurchaseReminderItem;
import com.hairlounge.mirae.domain.sales.dto.RepurchaseReminderResponse;
import com.hairlounge.mirae.domain.sales.service.SalesStatisticsQueryService;
import com.hairlounge.mirae.domain.user.domain.UserRole;
import com.hairlounge.mirae.global.config.AuthConfig;
import com.hairlounge.mirae.global.config.SecurityConfig;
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
import java.time.LocalDate;
import java.util.List;

import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * {@link RepurchaseReminderApiController} 테스트 — 재구매 알림 조회, 응답 형식, 권한. (T09-03)
 * ({@code @WebMvcTest} + 실제 SecurityConfig — 서비스는 Mock)
 */
@WebMvcTest(RepurchaseReminderApiController.class)
@Import({SecurityConfig.class, AuthConfig.class, AuthCookieWriter.class})
class RepurchaseReminderApiControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private SalesStatisticsQueryService queryService;
    @MockitoBean
    private AuthSessionService authSessionService;

    @Test
    @DisplayName("조회: 일반 사용자도 200 — {baseDate, fromDate, totalCount, content:[…]} (날짜는 yyyy-MM-dd, 지난 거래처는 daysUntil 음수, 대표자 휴대폰 칸 없음)")
    void reminders() throws Exception {
        given(queryService.repurchaseReminders()).willReturn(new RepurchaseReminderResponse(
                LocalDate.of(2026, 12, 11), LocalDate.of(2026, 6, 11), 12,
                List.of(new RepurchaseReminderItem(7L, "C-0007", "헤어살롱 봄", "031-123-4567", 4, 14,
                        LocalDate.of(2026, 11, 24), LocalDate.of(2026, 12, 8), -3, "파마약 1제"))));

        mockMvc.perform(get("/api/v1/repurchase-reminders").with(authentication(as(UserRole.USER))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.baseDate").value("2026-12-11"))
                .andExpect(jsonPath("$.fromDate").value("2026-06-11"))
                .andExpect(jsonPath("$.totalCount").value(12))
                .andExpect(jsonPath("$.content.length()").value(1))
                .andExpect(jsonPath("$.content[0].customerId").value(7))
                .andExpect(jsonPath("$.content[0].customerCode").value("C-0007"))
                .andExpect(jsonPath("$.content[0].salonName").value("헤어살롱 봄"))
                .andExpect(jsonPath("$.content[0].salonTel").value("031-123-4567"))
                .andExpect(jsonPath("$.content[0].purchaseCount").value(4))
                .andExpect(jsonPath("$.content[0].avgIntervalDays").value(14))
                .andExpect(jsonPath("$.content[0].lastOrderDate").value("2026-11-24"))
                .andExpect(jsonPath("$.content[0].expectedDate").value("2026-12-08"))
                .andExpect(jsonPath("$.content[0].daysUntil").value(-3))
                .andExpect(jsonPath("$.content[0].mainProductName").value("파마약 1제"))
                .andExpect(jsonPath("$.content[0].ownerPhone").doesNotExist());
    }

    @Test
    @DisplayName("조회: 관리자도 200 (역할 구분 없음)")
    void admin() throws Exception {
        given(queryService.repurchaseReminders()).willReturn(new RepurchaseReminderResponse(
                LocalDate.of(2026, 12, 11), LocalDate.of(2026, 6, 11), 0, List.of()));

        mockMvc.perform(get("/api/v1/repurchase-reminders").with(authentication(as(UserRole.ADMIN))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalCount").value(0))
                .andExpect(jsonPath("$.content.length()").value(0));
    }

    @Test
    @DisplayName("비로그인: 401, 서비스를 부르지 않는다")
    void anonymous() throws Exception {
        mockMvc.perform(get("/api/v1/repurchase-reminders"))
                .andExpect(status().isUnauthorized());
        verifyNoInteractions(queryService);
    }

    private static UsernamePasswordAuthenticationToken as(UserRole role) {
        LoginUser user = new LoginUser(1L, "테스트", role, "sid", "jti", Instant.now().plusSeconds(600));
        return UsernamePasswordAuthenticationToken.authenticated(user, null, user.authorities());
    }
}
