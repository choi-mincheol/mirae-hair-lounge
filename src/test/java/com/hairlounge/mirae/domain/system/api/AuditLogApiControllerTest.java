package com.hairlounge.mirae.domain.system.api;

import com.hairlounge.mirae.domain.auth.service.AuthCookieWriter;
import com.hairlounge.mirae.domain.auth.service.AuthSessionService;
import com.hairlounge.mirae.domain.user.domain.UserRole;
import com.hairlounge.mirae.global.audit.AuditAction;
import com.hairlounge.mirae.global.audit.AuditLogQueryService;
import com.hairlounge.mirae.global.audit.AuditLogResponse;
import com.hairlounge.mirae.global.audit.AuditTargetType;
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
import java.util.Map;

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
 * {@link AuditLogApiController} 테스트 — 관리자 조회·상세가 JSON 객체로·권한·입력 검증. (T08-02)
 * ({@code @WebMvcTest} + 실제 SecurityConfig — 서비스는 Mock)
 */
@WebMvcTest(AuditLogApiController.class)
@Import({SecurityConfig.class, AuthConfig.class, AuthCookieWriter.class})
class AuditLogApiControllerTest {

    private static final String URL = "/api/v1/audit-logs";

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private AuditLogQueryService queryService;
    @MockitoBean
    private AuthSessionService authSessionService;

    @Test
    @DisplayName("관리자: 200 공통 페이지 응답, 조건을 서비스에 그대로 전달, 상세는 문자열이 아니라 JSON 객체")
    void adminLists() throws Exception {
        AuditLogResponse log = new AuditLogResponse(3L, OffsetDateTime.of(2026, 12, 8, 1, 0, 0, 0, ZoneOffset.UTC), 7L, "admin1",
                "관리자", AuditAction.CHANGE_ROLE, AuditTargetType.USER, 9L,
                Map.of("changes", Map.of("role", Map.of("before", "USER", "after", "ADMIN"))), "127.0.0.1");
        given(queryService.search(eq(LocalDate.of(2026, 12, 1)), eq(LocalDate.of(2026, 12, 8)), eq("admin1"),
                eq(AuditAction.CHANGE_ROLE), eq(AuditTargetType.USER), eq(9L), any()))
                .willReturn(PageResponse.of(List.of(log), new PageRequest(0, 20), 1));

        mockMvc.perform(get(URL).with(authentication(as(UserRole.ADMIN)))
                        .param("from", "2026-12-01").param("to", "2026-12-08").param("loginId", "admin1")
                        .param("action", "CHANGE_ROLE").param("targetType", "USER").param("targetId", "9"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].action").value("CHANGE_ROLE"))
                .andExpect(jsonPath("$.content[0].loginId").value("admin1"))
                .andExpect(jsonPath("$.content[0].userName").value("관리자"))
                .andExpect(jsonPath("$.content[0].detail.changes.role.after").value("ADMIN"))
                .andExpect(jsonPath("$.content[0].clientIp").value("127.0.0.1"));
    }

    @Test
    @DisplayName("관리자: 조건 없이 부르면 기간·조건 모두 null 로 (기본 7일은 서비스가), 페이지 0·20")
    void adminDefaults() throws Exception {
        given(queryService.search(any(), any(), any(), any(), any(), any(), any()))
                .willReturn(PageResponse.of(List.of(), new PageRequest(0, 20), 0));

        mockMvc.perform(get(URL).with(authentication(as(UserRole.ADMIN)))).andExpect(status().isOk());

        verify(queryService).search(null, null, null, null, null, null, new PageRequest(0, 20));
    }

    @Test
    @DisplayName("관리자: 정해지지 않은 행위·대상 값, 날짜 형식 오류, size 101 → 400 (서비스 호출 없음)")
    void invalidInput() throws Exception {
        mockMvc.perform(get(URL).with(authentication(as(UserRole.ADMIN))).param("action", "HACK")).andExpect(status().isBadRequest());
        mockMvc.perform(get(URL).with(authentication(as(UserRole.ADMIN))).param("targetType", "ORDER")).andExpect(status().isBadRequest());
        mockMvc.perform(get(URL).with(authentication(as(UserRole.ADMIN))).param("from", "2026/12/01")).andExpect(status().isBadRequest());
        mockMvc.perform(get(URL).with(authentication(as(UserRole.ADMIN))).param("size", "101")).andExpect(status().isBadRequest());
        verifyNoInteractions(queryService);
    }

    @Test
    @DisplayName("일반 사용자 403(날짜 형식이 틀려도 400 이 아니라 403 — URL 규칙, S-042), 비로그인 401")
    void permissions() throws Exception {
        mockMvc.perform(get(URL).with(authentication(as(UserRole.USER))))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("ACCESS_DENIED"));
        mockMvc.perform(get(URL).with(authentication(as(UserRole.USER))).param("from", "bad-date"))
                .andExpect(status().isForbidden());
        mockMvc.perform(get(URL)).andExpect(status().isUnauthorized());
        verifyNoInteractions(queryService);
    }

    private static UsernamePasswordAuthenticationToken as(UserRole role) {
        LoginUser user = new LoginUser(1L, "테스트", role, "sid", "jti", Instant.now().plusSeconds(600));
        return UsernamePasswordAuthenticationToken.authenticated(user, null, user.authorities());
    }
}
