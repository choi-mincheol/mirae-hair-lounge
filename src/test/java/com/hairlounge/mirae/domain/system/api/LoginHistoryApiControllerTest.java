package com.hairlounge.mirae.domain.system.api;

import com.hairlounge.mirae.domain.auth.domain.LoginEventType;
import com.hairlounge.mirae.domain.auth.domain.LoginFailReason;
import com.hairlounge.mirae.domain.auth.dto.LoginHistoryResponse;
import com.hairlounge.mirae.domain.auth.dto.RepeatedLoginFailureResponse;
import com.hairlounge.mirae.domain.auth.service.AuthCookieWriter;
import com.hairlounge.mirae.domain.auth.service.AuthSessionService;
import com.hairlounge.mirae.domain.auth.service.LoginHistoryQueryService;
import com.hairlounge.mirae.domain.user.domain.UserRole;
import com.hairlounge.mirae.global.common.PageRequest;
import com.hairlounge.mirae.global.common.PageResponse;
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
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * {@link LoginHistoryApiController} 테스트 — 목록·반복 실패, 권한(일반 사용자 403 — 잘못된 입력에도), 입력 검증. (T08-02b)
 */
@WebMvcTest(LoginHistoryApiController.class)
@Import({SecurityConfig.class, AuthConfig.class, AuthCookieWriter.class})
class LoginHistoryApiControllerTest {

    private static final String URL = "/api/v1/login-histories";
    private static final OffsetDateTime T = OffsetDateTime.of(2026, 12, 8, 1, 0, 0, 0, ZoneOffset.UTC);

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private LoginHistoryQueryService queryService;
    @MockitoBean
    private AuthSessionService authSessionService;

    @Test
    @DisplayName("관리자 목록: 200, 조건 전달, 가린 아이디·등록 여부·실패 사유·브라우저 정보")
    void adminLists() throws Exception {
        LoginHistoryResponse row = new LoginHistoryResponse(5L, T, null, "pa****", false, null, LoginEventType.LOGIN_FAIL,
                LoginFailReason.BAD_CREDENTIALS, "10.0.0.2", "Mozilla/5.0");
        given(queryService.search(eq(LocalDate.of(2026, 12, 1)), eq(LocalDate.of(2026, 12, 8)), eq("x"), eq(LoginEventType.LOGIN_FAIL),
                eq("10.0.0.2"), any())).willReturn(PageResponse.of(List.of(row), new PageRequest(0, 20), 1));

        mockMvc.perform(get(URL).with(authentication(as(UserRole.ADMIN))).param("from", "2026-12-01").param("to", "2026-12-08")
                        .param("loginId", "x").param("eventType", "LOGIN_FAIL").param("clientIp", "10.0.0.2"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].loginId").value("pa****"))
                .andExpect(jsonPath("$.content[0].registered").value(false))
                .andExpect(jsonPath("$.content[0].failReason").value("BAD_CREDENTIALS"))
                .andExpect(jsonPath("$.content[0].userAgent").value("Mozilla/5.0"));
    }

    @Test
    @DisplayName("관리자 반복 실패: 200 배열 — 기간 비우면 null 로 전달(기본 30일은 서비스가)")
    void adminRepeatedFailures() throws Exception {
        given(queryService.repeatedFailures(null, null)).willReturn(List.of(new RepeatedLoginFailureResponse("staff01", true, 6, 2, T, T, true)));

        mockMvc.perform(get(URL + "/repeated-failures").with(authentication(as(UserRole.ADMIN))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].loginId").value("staff01"))
                .andExpect(jsonPath("$[0].failCount").value(6))
                .andExpect(jsonPath("$[0].ipCount").value(2))
                .andExpect(jsonPath("$[0].locked").value(true));
        verify(queryService).repeatedFailures(null, null);
    }

    @Test
    @DisplayName("관리자: 정해지지 않은 이벤트, 날짜 형식 오류, IP 46자 → 400 (서비스 호출 없음)")
    void invalidInput() throws Exception {
        mockMvc.perform(get(URL).with(authentication(as(UserRole.ADMIN))).param("eventType", "HACK")).andExpect(status().isBadRequest());
        mockMvc.perform(get(URL).with(authentication(as(UserRole.ADMIN))).param("to", "20261208")).andExpect(status().isBadRequest());
        mockMvc.perform(get(URL).with(authentication(as(UserRole.ADMIN))).param("clientIp", "1".repeat(46))).andExpect(status().isBadRequest());
        mockMvc.perform(get(URL + "/repeated-failures").with(authentication(as(UserRole.ADMIN))).param("from", "x")).andExpect(status().isBadRequest());
        verifyNoInteractions(queryService);
    }

    @Test
    @DisplayName("일반 사용자: 목록·반복 실패 403 (잘못된 입력에도 403 — URL 규칙, S-042), 비로그인 401")
    void permissions() throws Exception {
        mockMvc.perform(get(URL).with(authentication(as(UserRole.USER)))).andExpect(status().isForbidden());
        mockMvc.perform(get(URL).with(authentication(as(UserRole.USER))).param("eventType", "HACK"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("ACCESS_DENIED"));
        mockMvc.perform(get(URL + "/repeated-failures").with(authentication(as(UserRole.USER))).param("from", "x"))
                .andExpect(status().isForbidden());
        mockMvc.perform(get(URL)).andExpect(status().isUnauthorized());
        verifyNoInteractions(queryService);
    }

    private static UsernamePasswordAuthenticationToken as(UserRole role) {
        LoginUser user = new LoginUser(1L, "테스트", role, "sid", "jti", Instant.now().plusSeconds(600));
        return UsernamePasswordAuthenticationToken.authenticated(user, null, user.authorities());
    }
}
