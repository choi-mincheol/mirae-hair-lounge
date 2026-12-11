package com.hairlounge.mirae.domain.customer.api;

import com.hairlounge.mirae.domain.customer.domain.CustomerStatus;
import com.hairlounge.mirae.domain.customer.dto.CustomerExportRequest;
import com.hairlounge.mirae.domain.customer.service.CustomerExportService;
import com.hairlounge.mirae.domain.auth.service.AuthCookieWriter;
import com.hairlounge.mirae.domain.auth.service.AuthSessionService;
import com.hairlounge.mirae.domain.user.domain.UserRole;
import com.hairlounge.mirae.global.common.CsvFile;
import com.hairlounge.mirae.global.common.DownloadReason;
import com.hairlounge.mirae.global.common.ExportReasonRequest;
import com.hairlounge.mirae.global.config.AuthConfig;
import com.hairlounge.mirae.global.config.SecurityConfig;
import com.hairlounge.mirae.global.security.LoginUser;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.nio.charset.StandardCharsets;
import java.time.Instant;

import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * {@link CustomerExportApiController} 테스트 — 거래처 CSV: 일반 사용자도 200(거래처 비활성·삭제 규칙 ADMIN 에 걸리지 않음), 바인딩,
 * 400(사유·지역 30자), CSRF 403·401. (T09-04b)
 */
@WebMvcTest(CustomerExportApiController.class)
@Import({SecurityConfig.class, AuthConfig.class, AuthCookieWriter.class})
class CustomerExportApiControllerTest {

    private static final String URL = "/api/v1/customer-exports";
    private static final String ACCEPT = "text/csv, application/problem+json, application/json";
    private static final String BODY = "{\"keyword\":\"봄\",\"region\":\"수원\",\"status\":\"ACTIVE\",\"reason\":{\"type\":\"TAX_REPORT\"}}";

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private CustomerExportService exportService;
    @MockitoBean
    private AuthSessionService authSessionService;

    @Test
    @DisplayName("일반 사용자 200 — 본문을 요청 record 로, text/csv·파일 이름·X-Row-Count·본문 그대로")
    void export() throws Exception {
        byte[] bytes = "\uFEFF거래처 코드\r\n".getBytes(StandardCharsets.UTF_8);
        given(exportService.export(anyLong(), any())).willReturn(new CsvFile("거래처목록_20261211.csv", bytes, 0));

        mockMvc.perform(post(URL).with(csrf()).with(authentication(as(UserRole.USER)))
                        .contentType(MediaType.APPLICATION_JSON).accept(ACCEPT).content(BODY))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Type", "text/csv;charset=UTF-8"))
                .andExpect(header().string("Content-Disposition", containsString("filename*=UTF-8''")))
                .andExpect(header().string("X-Row-Count", "0"))
                .andExpect(content().bytes(bytes));
        verify(exportService).export(eq(1L), eq(new CustomerExportRequest("봄", "수원", CustomerStatus.ACTIVE, null,
                new ExportReasonRequest(DownloadReason.TAX_REPORT, null))));
    }

    @Test
    @DisplayName("400: 사유 없음·지역 31자 (서비스 안 부름) / CSRF 없음 403 / 비로그인 401")
    void rejects() throws Exception {
        for (String body : new String[]{"{\"keyword\":\"a\"}", "{\"region\":\"" + "가".repeat(31) + "\",\"reason\":{\"type\":\"BACKUP\"}}"}) {
            mockMvc.perform(post(URL).with(csrf()).with(authentication(as(UserRole.USER)))
                            .contentType(MediaType.APPLICATION_JSON).accept(ACCEPT).content(body))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("INVALID_INPUT"));
        }
        mockMvc.perform(post(URL).with(authentication(as(UserRole.USER))).contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isForbidden());
        mockMvc.perform(post(URL).with(csrf()).contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isUnauthorized());
        verifyNoInteractions(exportService);
    }

    private static UsernamePasswordAuthenticationToken as(UserRole role) {
        LoginUser user = new LoginUser(1L, "테스트", role, "sid", "jti", Instant.now().plusSeconds(600));
        return UsernamePasswordAuthenticationToken.authenticated(user, null, user.authorities());
    }
}
