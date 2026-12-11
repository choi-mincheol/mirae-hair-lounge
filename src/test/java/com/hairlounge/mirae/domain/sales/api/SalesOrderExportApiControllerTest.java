package com.hairlounge.mirae.domain.sales.api;

import com.hairlounge.mirae.domain.auth.service.AuthCookieWriter;
import com.hairlounge.mirae.domain.auth.service.AuthSessionService;
import com.hairlounge.mirae.domain.sales.domain.SalesOrderStatus;
import com.hairlounge.mirae.domain.sales.dto.SalesOrderExportRequest;
import com.hairlounge.mirae.domain.sales.service.SalesOrderExportService;
import com.hairlounge.mirae.domain.user.domain.UserRole;
import com.hairlounge.mirae.global.common.CsvFile;
import com.hairlounge.mirae.global.common.DownloadReason;
import com.hairlounge.mirae.global.common.ExportReasonRequest;
import com.hairlounge.mirae.global.config.AuthConfig;
import com.hairlounge.mirae.global.config.SecurityConfig;
import com.hairlounge.mirae.global.error.BusinessException;
import com.hairlounge.mirae.global.error.ErrorCode;
import com.hairlounge.mirae.global.error.FieldErrorDetail;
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
import java.time.LocalDate;
import java.util.List;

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
 * {@link SalesOrderExportApiController} 테스트 — 판매 CSV 응답 헤더(text/csv·한글 파일 이름·저장 금지·줄 수), 본문 바인딩,
 * 입력 검증·ProblemDetail, 권한·CSRF. (T09-04 — {@code @WebMvcTest} + 실제 SecurityConfig, 서비스는 Mock)
 */
@WebMvcTest(SalesOrderExportApiController.class)
@Import({SecurityConfig.class, AuthConfig.class, AuthCookieWriter.class})
class SalesOrderExportApiControllerTest {

    private static final String URL = "/api/v1/sales-order-exports";
    private static final String ACCEPT = "text/csv, application/problem+json, application/json";
    private static final String BODY = """
            {"keyword":"봄","customerId":7,"status":"CONFIRMED","from":"2026-12-01","to":"2026-12-11","sort":"orderDate,desc",
             "reason":{"type":"TAX_REPORT","text":null}}""";

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private SalesOrderExportService exportService;
    @MockitoBean
    private AuthSessionService authSessionService;

    @Test
    @DisplayName("일반 사용자 200: text/csv;charset=UTF-8, 첨부 파일 이름(RFC 5987 한글), Cache-Control no-store, X-Row-Count, 본문 바이트 그대로 / 본문을 요청 record 로 바인딩, 행위자 = 로그인 사용자")
    void export() throws Exception {
        byte[] bytes = "﻿판매일\r\n".getBytes(StandardCharsets.UTF_8);
        given(exportService.export(anyLong(), any())).willReturn(new CsvFile("판매목록_20261201-20261211.csv", bytes, 0));

        mockMvc.perform(post(URL).with(csrf()).with(authentication(as(UserRole.USER)))
                        .contentType(MediaType.APPLICATION_JSON).accept(ACCEPT).content(BODY))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Type", "text/csv;charset=UTF-8"))
                .andExpect(header().string("Content-Disposition", containsString("attachment")))
                .andExpect(header().string("Content-Disposition",
                        containsString("filename*=UTF-8''%ED%8C%90%EB%A7%A4%EB%AA%A9%EB%A1%9D_20261201-20261211.csv")))
                .andExpect(header().string("Cache-Control", containsString("no-store")))
                .andExpect(header().string("X-Row-Count", "0"))
                .andExpect(content().bytes(bytes));

        verify(exportService).export(eq(1L), eq(new SalesOrderExportRequest("봄", 7L, SalesOrderStatus.CONFIRMED,
                LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 11), "orderDate,desc",
                new ExportReasonRequest(DownloadReason.TAX_REPORT, null))));
    }

    @Test
    @DisplayName("400 (서비스 안 부름): 사유 없음·사유 종류 없음·모르는 사유·기타 사유 50자 초과·검색어 50자 초과·날짜 형식 틀림 — ProblemDetail INVALID_INPUT")
    void invalidBody() throws Exception {
        String[] bodies = {
                "{\"from\":\"2026-12-01\",\"to\":\"2026-12-11\"}",
                "{\"from\":\"2026-12-01\",\"to\":\"2026-12-11\",\"reason\":{}}",
                "{\"from\":\"2026-12-01\",\"to\":\"2026-12-11\",\"reason\":{\"type\":\"FUN\"}}",
                "{\"from\":\"2026-12-01\",\"to\":\"2026-12-11\",\"reason\":{\"type\":\"OTHER\",\"text\":\"" + "가".repeat(51) + "\"}}",
                "{\"keyword\":\"" + "가".repeat(51) + "\",\"reason\":{\"type\":\"BACKUP\"}}",
                "{\"from\":\"2026/12/01\",\"reason\":{\"type\":\"BACKUP\"}}"
        };
        for (String body : bodies) {
            mockMvc.perform(post(URL).with(csrf()).with(authentication(as(UserRole.USER)))
                            .contentType(MediaType.APPLICATION_JSON).accept(ACCEPT).content(body))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("INVALID_INPUT"));
        }
        verifyNoInteractions(exportService);
    }

    @Test
    @DisplayName("400: 서비스의 입력 오류(2만 건 초과 등)는 ProblemDetail + 필드 오류 — 화면 Accept(text/csv 포함)여도 JSON 오류 본문")
    void serviceError() throws Exception {
        given(exportService.export(anyLong(), any())).willThrow(new BusinessException(ErrorCode.INVALID_INPUT, null,
                List.of(new FieldErrorDetail("from", "내려받을 판매가 20,000건을 넘습니다. 기간을 줄여 주세요."))));

        mockMvc.perform(post(URL).with(csrf()).with(authentication(as(UserRole.ADMIN)))
                        .contentType(MediaType.APPLICATION_JSON).accept(ACCEPT).content(BODY))
                .andExpect(status().isBadRequest())
                .andExpect(header().string("Content-Type", containsString("application/problem+json")))
                .andExpect(jsonPath("$.errors[0].field").value("from"))
                .andExpect(jsonPath("$.errors[0].reason").value("내려받을 판매가 20,000건을 넘습니다. 기간을 줄여 주세요."));
    }

    @Test
    @DisplayName("CSRF 토큰 없으면 403, 비로그인 401 — 서비스를 부르지 않는다")
    void securityRules() throws Exception {
        mockMvc.perform(post(URL).with(authentication(as(UserRole.USER)))
                        .contentType(MediaType.APPLICATION_JSON).accept(ACCEPT).content(BODY))
                .andExpect(status().isForbidden());
        mockMvc.perform(post(URL).with(csrf()).contentType(MediaType.APPLICATION_JSON).accept(ACCEPT).content(BODY))
                .andExpect(status().isUnauthorized());
        verifyNoInteractions(exportService);
    }

    private static UsernamePasswordAuthenticationToken as(UserRole role) {
        LoginUser user = new LoginUser(1L, "테스트", role, "sid", "jti", Instant.now().plusSeconds(600));
        return UsernamePasswordAuthenticationToken.authenticated(user, null, user.authorities());
    }
}
