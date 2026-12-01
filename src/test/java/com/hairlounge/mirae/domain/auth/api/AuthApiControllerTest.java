package com.hairlounge.mirae.domain.auth.api;

import com.hairlounge.mirae.domain.auth.dto.LoginRequest;
import com.hairlounge.mirae.domain.auth.dto.LoginResponse;
import com.hairlounge.mirae.domain.auth.service.AuthCookieWriter;
import com.hairlounge.mirae.domain.auth.service.LoginResult;
import com.hairlounge.mirae.domain.auth.service.LoginService;
import com.hairlounge.mirae.domain.auth.service.SessionStore;
import com.hairlounge.mirae.global.security.jwt.JwtProvider;
import com.hairlounge.mirae.domain.user.domain.UserRole;
import com.hairlounge.mirae.global.config.AuthConfig;
import com.hairlounge.mirae.global.config.SecurityConfig;
import com.hairlounge.mirae.global.error.BusinessException;
import com.hairlounge.mirae.global.error.ErrorCode;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import static org.hamcrest.Matchers.allOf;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * {@link AuthApiController} 테스트. (T01-03, {@code @WebMvcTest} + 실제 SecurityConfig — 서비스는 Mock)
 *
 * <p>상태 코드·Location·쿠키 속성·ProblemDetail, 로그인 없이 호출 가능, CSRF 보호 유지를 확인한다.</p>
 */
@WebMvcTest(AuthApiController.class)
@Import({SecurityConfig.class, AuthConfig.class, AuthCookieWriter.class})
class AuthApiControllerTest {

    private static final String URL = "/api/v1/auth/sessions";
    private static final String BODY = "{\"loginId\":\"admin01\",\"password\":\"Right#pw1\"}";

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private LoginService loginService;

    /** SecurityConfig 의 JWT 인증 필터가 쓰는 구성요소 (이 테스트에서는 쿠키 인증을 쓰지 않음) */
    @MockitoBean
    private JwtProvider jwtProvider;
    @MockitoBean
    private SessionStore sessionStore;

    @Test
    @DisplayName("로그인 성공: 201 + Location + HttpOnly·SameSite=Strict 세션 쿠키 2개 + 사용자 요약 (본문에 토큰 없음)")
    void loginSuccess() throws Exception {
        given(loginService.login(any(), anyString(), any())).willReturn(new LoginResult(
                new LoginResponse(1L, "최대표", UserRole.ADMIN, true), "jwt-access-token", "refresh-token-raw"));

        mockMvc.perform(loginRequest(BODY).header(HttpHeaders.USER_AGENT, "Chrome/1"))
                .andExpect(status().isCreated())
                .andExpect(header().string(HttpHeaders.LOCATION, "/api/v1/auth/sessions/current"))
                .andExpect(header().stringValues(HttpHeaders.SET_COOKIE, hasItem(allOf(
                        containsString("MIRAE_AT=jwt-access-token"), containsString("HttpOnly"),
                        containsString("SameSite=Strict"), containsString("Path=/"),
                        not(containsString("Max-Age")), not(containsString("Secure"))))))
                .andExpect(header().stringValues(HttpHeaders.SET_COOKIE, hasItem(allOf(
                        containsString("MIRAE_RT=refresh-token-raw"), containsString("HttpOnly"),
                        containsString("SameSite=Strict")))))
                .andExpect(jsonPath("$.userId").value(1))
                .andExpect(jsonPath("$.userName").value("최대표"))
                .andExpect(jsonPath("$.role").value("ADMIN"))
                .andExpect(jsonPath("$.mustChangePassword").value(true))
                .andExpect(content().string(allOf(
                        not(containsString("jwt-access-token")), not(containsString("refresh-token-raw")),
                        not(containsString("password")))));

        // 접속 IP 는 remoteAddr, 브라우저 정보는 User-Agent 헤더로 서비스에 전달된다
        verify(loginService).login(eq(new LoginRequest("admin01", "Right#pw1")), eq("127.0.0.1"), eq("Chrome/1"));
    }

    @Test
    @DisplayName("로그인 실패: 401 ProblemDetail LOGIN_FAILED (아이디·비밀번호 중 무엇이 틀렸는지 알려 주지 않음), 쿠키 없음")
    void loginFailed() throws Exception {
        given(loginService.login(any(), anyString(), any())).willThrow(new BusinessException(ErrorCode.LOGIN_FAILED));

        mockMvc.perform(loginRequest(BODY))
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentType("application/problem+json;charset=UTF-8"))
                .andExpect(jsonPath("$.code").value("LOGIN_FAILED"))
                .andExpect(jsonPath("$.detail").value("아이디 또는 비밀번호가 올바르지 않습니다."))
                .andExpect(header().doesNotExist(HttpHeaders.SET_COOKIE));
    }

    @Test
    @DisplayName("계정 잠김: 401 ProblemDetail ACCOUNT_LOCKED")
    void accountLocked() throws Exception {
        given(loginService.login(any(), anyString(), any())).willThrow(new BusinessException(ErrorCode.ACCOUNT_LOCKED));

        mockMvc.perform(loginRequest(BODY))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("ACCOUNT_LOCKED"));
    }

    @Test
    @DisplayName("아이디·비밀번호 누락: 400 INVALID_INPUT, 필드별 사유 (입력값은 응답에 없음), 서비스 호출 안 함")
    void validationFailure() throws Exception {
        mockMvc.perform(loginRequest("{\"loginId\":\" \",\"password\":\"\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_INPUT"))
                .andExpect(jsonPath("$.errors[?(@.field == 'loginId')]").exists())
                .andExpect(jsonPath("$.errors[?(@.field == 'password')]").exists());
        verifyNoInteractions(loginService);
    }

    @Test
    @DisplayName("CSRF 토큰 없이 로그인 요청하면 403 (로그인 API 도 CSRF 보호 유지)")
    void csrfRequired() throws Exception {
        mockMvc.perform(post(URL).contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isForbidden());
        verifyNoInteractions(loginService);
    }

    @Test
    @DisplayName("로그인 API 는 인증 없이 호출할 수 있지만, 같은 경로의 다른 메서드(GET)는 여전히 인증이 필요하다")
    void onlyLoginIsPermitted() throws Exception {
        given(loginService.login(any(), anyString(), any())).willThrow(new BusinessException(ErrorCode.LOGIN_FAILED));

        // 인증 정보 없이도 컨트롤러까지 도달 (401 이 Security 가 아닌 LOGIN_FAILED ProblemDetail)
        mockMvc.perform(loginRequest(BODY)).andExpect(jsonPath("$.code").value("LOGIN_FAILED"));
        mockMvc.perform(get(URL).accept(MediaType.APPLICATION_JSON)).andExpect(status().isUnauthorized())
                .andExpect(content().string(not(containsString("LOGIN_FAILED"))));
    }

    /** 인증 없이, CSRF 토큰만 붙인 로그인 요청 */
    private static MockHttpServletRequestBuilder loginRequest(String body) {
        return post(URL).with(csrf()).contentType(MediaType.APPLICATION_JSON).content(body);
    }
}
