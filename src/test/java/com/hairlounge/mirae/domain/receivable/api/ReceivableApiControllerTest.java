package com.hairlounge.mirae.domain.receivable.api;

import com.hairlounge.mirae.domain.auth.service.AuthCookieWriter;
import com.hairlounge.mirae.domain.auth.service.AuthSessionService;
import com.hairlounge.mirae.domain.customer.domain.CustomerStatus;
import com.hairlounge.mirae.domain.receivable.dto.ReceivablePageResponse;
import com.hairlounge.mirae.domain.receivable.dto.ReceivableResponse;
import com.hairlounge.mirae.domain.receivable.service.ReceivableQueryService;
import com.hairlounge.mirae.domain.user.domain.UserRole;
import com.hairlounge.mirae.global.common.PageRequest;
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
import java.util.List;

import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 미수금 현황 API 컨트롤러 테스트 (T09-01 — F-RCV-01).
 */
@WebMvcTest(ReceivableApiController.class)
@Import({SecurityConfig.class, AuthConfig.class, AuthCookieWriter.class})
class ReceivableApiControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private ReceivableQueryService queryService;
    @MockitoBean
    private AuthSessionService authSessionService;

    @Test
    @DisplayName("일반 사용자 200 — 기본값(기준일 없음·잔액 있는 거래처만 true·0페이지 20건), 응답에 기준일·합계 3개·선수금(음수)")
    void listDefaults() throws Exception {
        given(queryService.search(null, null, true, new PageRequest(0, 20), null)).willReturn(page());

        mockMvc.perform(get("/api/v1/receivables").with(authentication(as(UserRole.USER))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.asOf").value("2026-12-09"))
                .andExpect(jsonPath("$.content[0].outstanding").value(90000))
                .andExpect(jsonPath("$.content[0].lastReceiptDate").value("2026-12-07"))
                .andExpect(jsonPath("$.content[1].outstanding").value(-5000))
                .andExpect(jsonPath("$.content[1].lastReceiptDate").doesNotExist())
                .andExpect(jsonPath("$.salesTotal").value(160000))
                .andExpect(jsonPath("$.receiptTotal").value(75000))
                .andExpect(jsonPath("$.outstandingTotal").value(85000));
    }

    @Test
    @DisplayName("조건 전달: 기준일·검색어·잔액 조건 false·정렬·페이지")
    void listWithParams() throws Exception {
        given(queryService.search(LocalDate.of(2026, 11, 30), "봄", false, new PageRequest(2, 50), "salonName,asc")).willReturn(page());

        mockMvc.perform(get("/api/v1/receivables").with(authentication(as(UserRole.USER)))
                        .param("asOf", "2026-11-30").param("keyword", "봄").param("onlyOutstanding", "false")
                        .param("sort", "salonName,asc").param("page", "2").param("size", "50"))
                .andExpect(status().isOk());
    }

    @Test
    @DisplayName("입력 오류 400: 기준일 형식·잔액 조건 값·size 0·검색어 51자 — 서비스 호출 안 함 / 비로그인 401")
    void invalidAndUnauthenticated() throws Exception {
        for (String[] p : new String[][]{{"asOf", "20261209"}, {"onlyOutstanding", "maybe"}, {"size", "0"}, {"keyword", "가".repeat(51)}}) {
            mockMvc.perform(get("/api/v1/receivables").with(authentication(as(UserRole.USER))).param(p[0], p[1]))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("INVALID_INPUT"));
        }
        verifyNoInteractions(queryService);
        mockMvc.perform(get("/api/v1/receivables")).andExpect(status().isUnauthorized());
    }

    private static ReceivablePageResponse page() {
        return new ReceivablePageResponse(List.of(
                new ReceivableResponse(1L, "C-0001", "헤어살롱 봄", CustomerStatus.ACTIVE, new BigDecimal("150000"),
                        new BigDecimal("60000"), new BigDecimal("90000"), LocalDate.of(2026, 12, 7)),
                new ReceivableResponse(2L, "C-0002", "살롱 여름", CustomerStatus.INACTIVE, new BigDecimal("10000"),
                        new BigDecimal("15000"), new BigDecimal("-5000"), null)),
                0, 20, 2, 1, LocalDate.of(2026, 12, 9), new BigDecimal("160000"), new BigDecimal("75000"), new BigDecimal("85000"));
    }

    private static UsernamePasswordAuthenticationToken as(UserRole role) {
        LoginUser user = new LoginUser(1L, "테스트", role, "sid", "jti", Instant.now().plusSeconds(600));
        return UsernamePasswordAuthenticationToken.authenticated(user, null, user.authorities());
    }
}
