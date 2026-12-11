package com.hairlounge.mirae.domain.product.api;

import com.hairlounge.mirae.domain.product.domain.SkuStatus;
import com.hairlounge.mirae.domain.product.dto.ProductExportRequest;
import com.hairlounge.mirae.domain.product.service.ProductExportService;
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
import static org.mockito.ArgumentMatchers.anyBoolean;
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
 * {@link ProductExportApiController} 테스트 — 상품 CSV: 일반 사용자도 200(매입가 표시 여부를 역할로 넘김), 바인딩, 400, CSRF 403·401.
 * 주소가 {@code /api/v1/products/**} 밖이라 상품 메뉴 변경 규칙(ADMIN)에 걸리지 않음을 함께 확인한다. (T09-04b)
 */
@WebMvcTest(ProductExportApiController.class)
@Import({SecurityConfig.class, AuthConfig.class, AuthCookieWriter.class})
class ProductExportApiControllerTest {

    private static final String URL = "/api/v1/product-exports";
    private static final String ACCEPT = "text/csv, application/problem+json, application/json";
    private static final String BODY = "{\"keyword\":\"파마\",\"categoryId\":4,\"status\":\"ON_SALE\",\"reason\":{\"type\":\"BACKUP\"}}";

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private ProductExportService exportService;
    @MockitoBean
    private AuthSessionService authSessionService;

    @Test
    @DisplayName("일반 사용자 200 (상품 변경 규칙 ADMIN 에 걸리지 않음) — 매입가 표시 false, 관리자는 true / text/csv·파일 이름·본문 그대로")
    void exportByRole() throws Exception {
        byte[] bytes = "\uFEFF카테고리\r\n".getBytes(StandardCharsets.UTF_8);
        given(exportService.export(anyLong(), any(), anyBoolean())).willReturn(new CsvFile("상품목록_20261211.csv", bytes, 0));
        ProductExportRequest expected = new ProductExportRequest("파마", 4L, SkuStatus.ON_SALE, null,
                new ExportReasonRequest(DownloadReason.BACKUP, null));

        mockMvc.perform(post(URL).with(csrf()).with(authentication(as(UserRole.USER)))
                        .contentType(MediaType.APPLICATION_JSON).accept(ACCEPT).content(BODY))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Type", "text/csv;charset=UTF-8"))
                .andExpect(header().string("Content-Disposition", containsString("filename*=UTF-8''")))
                .andExpect(content().bytes(bytes));
        verify(exportService).export(eq(1L), eq(expected), eq(false));

        mockMvc.perform(post(URL).with(csrf()).with(authentication(as(UserRole.ADMIN)))
                        .contentType(MediaType.APPLICATION_JSON).accept(ACCEPT).content(BODY))
                .andExpect(status().isOk());
        verify(exportService).export(eq(1L), eq(expected), eq(true));
    }

    @Test
    @DisplayName("400: 사유 없음·모르는 상태 값 (서비스 안 부름) / CSRF 없음 403 / 비로그인 401")
    void rejects() throws Exception {
        for (String body : new String[]{"{\"keyword\":\"a\"}", "{\"status\":\"SOLD\",\"reason\":{\"type\":\"BACKUP\"}}"}) {
            mockMvc.perform(post(URL).with(csrf()).with(authentication(as(UserRole.USER)))
                            .contentType(MediaType.APPLICATION_JSON).accept(ACCEPT).content(body))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("INVALID_INPUT"));
        }
        mockMvc.perform(post(URL).with(authentication(as(UserRole.ADMIN))).contentType(MediaType.APPLICATION_JSON).content(BODY))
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
