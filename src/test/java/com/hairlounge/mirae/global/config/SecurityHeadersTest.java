package com.hairlounge.mirae.global.config;

import com.hairlounge.mirae.support.db.UseEmbeddedPostgres;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 보안 헤더 테스트. (T00-06, ISMS W-5)
 *
 * <p>화면·API·관리(actuator)·정적 파일·미인증 응답 <b>모두</b>에 보안 헤더 5종이 정확한 값으로 붙는지 확인한다.
 * 실제 서버의 오류 페이지(error dispatch)는 ErrorDispatchIntegrationTest 에서 확인한다.</p>
 *
 * <p>앱 전체를 띄워 실제 SecurityConfig 를 그대로 검증한다. (DB 는 테스트용 embedded PostgreSQL)</p>
 */
@SpringBootTest
@AutoConfigureMockMvc
@UseEmbeddedPostgres
class SecurityHeadersTest {

    @Autowired
    private MockMvc mockMvc;

    @Test
    @WithMockUser
    @DisplayName("화면(대시보드) 응답에 보안 헤더 5종이 붙는다")
    void screenResponseHasSecurityHeaders() throws Exception {
        assertSecurityHeaders(mockMvc.perform(get("/dashboard")).andExpect(status().isOk()));
    }

    @Test
    @WithMockUser
    @DisplayName("API 오류 응답에도 보안 헤더가 붙는다")
    void apiResponseHasSecurityHeaders() throws Exception {
        assertSecurityHeaders(mockMvc.perform(get("/api/v1/no-such-resources").accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isNotFound()));
    }

    @Test
    @WithMockUser
    @DisplayName("actuator health 응답에도 보안 헤더가 붙는다")
    void actuatorResponseHasSecurityHeaders() throws Exception {
        assertSecurityHeaders(mockMvc.perform(get("/actuator/health")).andExpect(status().isOk()));
    }

    @Test
    @DisplayName("미인증 요청도 지금처럼 401 이며(인증 동작 무변경), 보안 헤더가 붙는다")
    void unauthenticatedRequestStillRejectedWithHeaders() throws Exception {
        assertSecurityHeaders(mockMvc.perform(get("/api/v1/anything").accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isUnauthorized()));
    }

    @Test
    @WithMockUser
    @DisplayName("정적 파일(CSS·JS·아이콘)은 저장소 안에서 올바른 형식으로 제공되고 보안 헤더가 붙는다")
    void staticResourcesAreServedLocally() throws Exception {
        assertSecurityHeaders(mockMvc.perform(get("/css/app.css"))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith("text/css")));
        mockMvc.perform(get("/js/common/api.js"))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Type", containsString("javascript")));
        mockMvc.perform(get("/js/common/notify.js")).andExpect(status().isOk());
        mockMvc.perform(get("/js/dashboard/index.js")).andExpect(status().isOk());
        mockMvc.perform(get("/favicon.svg"))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith("image/svg+xml"));
    }

    /** 보안 헤더 5종을 정확한 값으로 검사한다. (값이 약해지면 실패하도록 부분 일치가 아닌 전체 일치) */
    private static void assertSecurityHeaders(ResultActions result) throws Exception {
        result
                .andExpect(header().string("Content-Security-Policy", SecurityConfig.CONTENT_SECURITY_POLICY))
                .andExpect(header().string("Content-Security-Policy", containsString("script-src 'self'")))
                .andExpect(header().string("Content-Security-Policy", containsString("frame-ancestors 'none'")))
                .andExpect(header().string("X-Frame-Options", "DENY"))
                .andExpect(header().string("X-Content-Type-Options", "nosniff"))
                .andExpect(header().string("Referrer-Policy", "same-origin"))
                .andExpect(header().string("Permissions-Policy", "camera=(), microphone=(), geolocation=(), payment=()"));
    }
}
