package com.hairlounge.mirae.domain.dashboard.api;

import com.hairlounge.mirae.domain.auth.service.AuthCookieWriter;
import com.hairlounge.mirae.domain.auth.service.AuthSessionService;
import com.hairlounge.mirae.domain.dashboard.dto.DashboardSummaryResponse;
import com.hairlounge.mirae.domain.dashboard.service.DashboardQueryService;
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

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * {@link DashboardApiController} 테스트 — 대시보드 요약, 역할별 칸(관리자 할 일), 권한. (T07-01)
 * ({@code @WebMvcTest} + 실제 SecurityConfig — 서비스는 Mock)
 */
@WebMvcTest(DashboardApiController.class)
@Import({SecurityConfig.class, AuthConfig.class, AuthCookieWriter.class})
class DashboardApiControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private DashboardQueryService queryService;
    @MockitoBean
    private AuthSessionService authSessionService;

    @Test
    @DisplayName("일반 사용자: 200, 서비스에 admin=false, 매출·건수·미확정·재고 부족 칸이 있고 관리자 칸(잠긴·미접속 계정)은 아예 없다")
    void user() throws Exception {
        given(queryService.summary(false)).willReturn(summary(null, null));

        mockMvc.perform(get("/api/v1/dashboard-summaries/current").with(authentication(as(UserRole.USER))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.baseDate").value("2026-12-08"))
                .andExpect(jsonPath("$.todaySales").value(110000))
                .andExpect(jsonPath("$.todayCount").value(2))
                .andExpect(jsonPath("$.monthSales").value(880000))
                .andExpect(jsonPath("$.monthCount").value(9))
                .andExpect(jsonPath("$.prevMonthSameDaySales").value(660000))
                .andExpect(jsonPath("$.prevMonthSameDayCount").value(7))
                .andExpect(jsonPath("$.draftCount").value(3))
                .andExpect(jsonPath("$.lowStockCount").value(4))
                // jsonPath(...).doesNotExist() 는 값이 null 이어도 통과한다 → 본문에 칸 이름 자체가 없어야 한다 (null 로 나가면 실패)
                .andExpect(content().string(not(containsString("lockedUserCount"))))
                .andExpect(content().string(not(containsString("inactiveUserCount"))));
    }

    @Test
    @DisplayName("관리자: 서비스에 admin=true, 잠긴 계정·90일 미접속 계정 수가 함께 (0 이어도 나온다)")
    void admin() throws Exception {
        given(queryService.summary(true)).willReturn(summary(1L, 0L));

        mockMvc.perform(get("/api/v1/dashboard-summaries/current").with(authentication(as(UserRole.ADMIN))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.lockedUserCount").value(1))
                .andExpect(jsonPath("$.inactiveUserCount").value(0));
    }

    @Test
    @DisplayName("비로그인: 401")
    void anonymous() throws Exception {
        mockMvc.perform(get("/api/v1/dashboard-summaries/current"))
                .andExpect(status().isUnauthorized());
        verifyNoInteractions(queryService);
    }

    private static DashboardSummaryResponse summary(Long locked, Long inactive) {
        return new DashboardSummaryResponse(LocalDate.of(2026, 12, 8), new BigDecimal("110000"), 2, new BigDecimal("880000"), 9,
                new BigDecimal("660000"), 7, 3, 4, locked, inactive);
    }

    private static UsernamePasswordAuthenticationToken as(UserRole role) {
        LoginUser user = new LoginUser(1L, "테스트", role, "sid", "jti", Instant.now().plusSeconds(600));
        return UsernamePasswordAuthenticationToken.authenticated(user, null, user.authorities());
    }
}
