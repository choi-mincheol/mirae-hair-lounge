package com.hairlounge.mirae.domain.user.api;

import com.hairlounge.mirae.domain.auth.service.AuthCookieWriter;
import com.hairlounge.mirae.domain.auth.service.AuthSessionService;
import com.hairlounge.mirae.domain.user.domain.UserRole;
import com.hairlounge.mirae.domain.user.dto.MeResponse;
import com.hairlounge.mirae.domain.user.dto.PasswordChangeRequest;
import com.hairlounge.mirae.domain.user.service.PasswordChangeService;
import com.hairlounge.mirae.global.config.AuthConfig;
import com.hairlounge.mirae.global.config.SecurityConfig;
import com.hairlounge.mirae.global.error.BusinessException;
import com.hairlounge.mirae.global.error.ErrorCode;
import com.hairlounge.mirae.global.error.FieldErrorDetail;
import com.hairlounge.mirae.global.security.LoginUser;
import com.hairlounge.mirae.global.security.jwt.JwtProvider;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.time.Instant;
import java.util.List;

import static org.hamcrest.Matchers.allOf;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.willThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * {@link UserMeApiController} 테스트. (T01-06, {@code @WebMvcTest} + 실제 SecurityConfig — 서비스는 Mock)
 */
@WebMvcTest(UserMeApiController.class)
@Import({SecurityConfig.class, AuthConfig.class, AuthCookieWriter.class})
class UserMeApiControllerTest {

    private static final String URL = "/api/v1/users/me/password";
    private static final String BODY =
            "{\"currentPassword\":\"Old#pass2026\",\"newPassword\":\"New#pass2026\",\"newPasswordConfirm\":\"New#pass2026\"}";

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private PasswordChangeService passwordChangeService;
    @MockitoBean
    private JwtProvider jwtProvider;
    @MockitoBean
    private AuthSessionService authSessionService;

    private final LoginUser user = new LoginUser(7L, "김직원", UserRole.USER, "sid-1", "jti-1",
            Instant.now().plusSeconds(600), true);

    @Test
    @DisplayName("비밀번호 변경 성공: 204 + 변경 필요 표시가 없는 새 Access Token 쿠키 (변경 강제 즉시 해제)")
    void changeSuccess() throws Exception {
        given(jwtProvider.createAccessToken(7L, UserRole.USER, "sid-1", "김직원", false)).willReturn("fresh-at");

        mockMvc.perform(changeRequest(BODY))
                .andExpect(status().isNoContent())
                .andExpect(header().stringValues(HttpHeaders.SET_COOKIE, hasItem(allOf(
                        containsString("MIRAE_AT=fresh-at"), containsString("HttpOnly"), containsString("SameSite=Strict")))))
                .andExpect(header().stringValues(HttpHeaders.SET_COOKIE, not(hasItem(containsString("MIRAE_RT=")))));
        verify(passwordChangeService).changePassword(eq(user), any(PasswordChangeRequest.class));
    }

    @Test
    @DisplayName("규칙 위반: 400 ProblemDetail PASSWORD_POLICY_VIOLATION + errors[] 위반 항목")
    void policyViolation() throws Exception {
        willThrow(new BusinessException(ErrorCode.PASSWORD_POLICY_VIOLATION, null,
                List.of(new FieldErrorDetail("newPassword", "같은 문자를 3번 이상 연속으로 쓸 수 없습니다."))))
                .given(passwordChangeService).changePassword(any(), any());

        mockMvc.perform(changeRequest(BODY))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.code").value("PASSWORD_POLICY_VIOLATION"))
                .andExpect(jsonPath("$.errors[0].field").value("newPassword"))
                .andExpect(jsonPath("$.errors[0].reason").value("같은 문자를 3번 이상 연속으로 쓸 수 없습니다."))
                .andExpect(header().doesNotExist(HttpHeaders.SET_COOKIE));
    }

    @Test
    @DisplayName("현재 비밀번호 불일치는 401 이 아니라 400 (화면이 로그인 화면으로 튕기지 않게)")
    void wrongCurrentPasswordIs400() throws Exception {
        willThrow(new BusinessException(ErrorCode.CURRENT_PASSWORD_MISMATCH)).given(passwordChangeService).changePassword(any(), any());

        mockMvc.perform(changeRequest(BODY))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("CURRENT_PASSWORD_MISMATCH"));
    }

    @Test
    @DisplayName("빈 값: 400 INVALID_INPUT (서비스 호출 안 함), 오류 응답에 비밀번호 값이 나오지 않음")
    void blankInput() throws Exception {
        mockMvc.perform(changeRequest("{\"currentPassword\":\"Old#pass2026\",\"newPassword\":\"\",\"newPasswordConfirm\":\"\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_INPUT"))
                .andExpect(content().string(not(containsString("Old#pass2026"))));
        verifyNoInteractions(passwordChangeService);
    }

    @Test
    @DisplayName("로그인하지 않으면 401, CSRF 토큰이 없으면 403")
    void securityRules() throws Exception {
        mockMvc.perform(put(URL).with(csrf()).contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(put(URL).with(authentication(auth())).contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isForbidden());
        verifyNoInteractions(passwordChangeService);
    }

    @Test
    @DisplayName("내 정보: 200 + 아이디·변경 필요·90일 경과 (비밀번호 해시 없음)")
    void me() throws Exception {
        given(passwordChangeService.me(user)).willReturn(new MeResponse(7L, "user07", "김직원", UserRole.USER, true, false));

        mockMvc.perform(get("/api/v1/users/me").with(authentication(auth())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.loginId").value("user07"))
                .andExpect(jsonPath("$.mustChangePassword").value(true))
                .andExpect(jsonPath("$.passwordExpired").value(false))
                .andExpect(jsonPath("$.passwordHash").doesNotExist());
    }

    @Test
    @DisplayName("변경 필요 사용자라도 내 정보·비밀번호 변경 API 는 막히지 않는다 (PasswordChangeRequiredFilter 허용 목록)")
    void allowedWhileChangeRequired() throws Exception {
        given(passwordChangeService.me(any())).willReturn(new MeResponse(7L, "user07", "김직원", UserRole.USER, true, false));
        given(jwtProvider.createAccessToken(7L, UserRole.USER, "sid-1", "김직원", false)).willReturn("fresh-at");

        mockMvc.perform(get("/api/v1/users/me").with(authentication(auth()))).andExpect(status().isOk());
        mockMvc.perform(changeRequest(BODY)).andExpect(status().isNoContent());
    }

    private UsernamePasswordAuthenticationToken auth() {
        return UsernamePasswordAuthenticationToken.authenticated(user, null, user.authorities());
    }

    private MockHttpServletRequestBuilder changeRequest(String body) {
        return put(URL).with(csrf()).with(authentication(auth())).contentType(MediaType.APPLICATION_JSON).content(body);
    }
}
