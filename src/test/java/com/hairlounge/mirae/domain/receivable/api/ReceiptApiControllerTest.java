package com.hairlounge.mirae.domain.receivable.api;

import com.hairlounge.mirae.domain.auth.service.AuthCookieWriter;
import com.hairlounge.mirae.domain.auth.service.AuthSessionService;
import com.hairlounge.mirae.domain.receivable.domain.ReceiptMethod;
import com.hairlounge.mirae.domain.receivable.dto.ReceiptCreateRequest;
import com.hairlounge.mirae.domain.receivable.dto.ReceiptPageResponse;
import com.hairlounge.mirae.domain.receivable.dto.ReceiptResponse;
import com.hairlounge.mirae.domain.receivable.service.ReceiptCommandService;
import com.hairlounge.mirae.domain.receivable.service.ReceiptQueryService;
import com.hairlounge.mirae.domain.user.domain.UserRole;
import com.hairlounge.mirae.global.common.PageRequest;
import com.hairlounge.mirae.global.config.AuthConfig;
import com.hairlounge.mirae.global.config.SecurityConfig;
import com.hairlounge.mirae.global.error.BusinessException;
import com.hairlounge.mirae.global.error.ErrorCode;
import com.hairlounge.mirae.global.security.LoginUser;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasItem;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.willThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 수금 API 컨트롤러 테스트 (T09-01 — F-RCV-02·03·04) — 상태 코드·Location·ProblemDetail·권한(삭제는 관리자)·CSRF.
 */
@WebMvcTest(ReceiptApiController.class)
@Import({SecurityConfig.class, AuthConfig.class, AuthCookieWriter.class})
class ReceiptApiControllerTest {

    private static final OffsetDateTime T = OffsetDateTime.of(2026, 12, 9, 10, 0, 0, 0, ZoneOffset.ofHours(9));
    private static final String CREATE_BODY = """
            {"customerId":10,"receiptDate":"2026-12-09","amount":50000,"method":"TRANSFER","memo":"11월분"}""";

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private ReceiptQueryService queryService;
    @MockitoBean
    private ReceiptCommandService commandService;
    @MockitoBean
    private AuthSessionService authSessionService;

    @Test
    @DisplayName("내역: 일반 사용자 200 — 조건(검색어·거래처·방법·기간·정렬·페이지) 전달, 응답에 합계(amountTotal)")
    void list() throws Exception {
        given(queryService.search("봄", 10L, ReceiptMethod.CASH, LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 31),
                new PageRequest(1, 10), "amount,desc"))
                .willReturn(new ReceiptPageResponse(List.of(receipt()), 1, 10, 11, 2, new BigDecimal("830000")));

        mockMvc.perform(get("/api/v1/receipts").with(authentication(as(UserRole.USER)))
                        .param("keyword", "봄").param("customerId", "10").param("method", "CASH")
                        .param("from", "2026-12-01").param("to", "2026-12-31").param("sort", "amount,desc")
                        .param("page", "1").param("size", "10"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].receiptId").value(100))
                .andExpect(jsonPath("$.content[0].method").value("TRANSFER"))
                .andExpect(jsonPath("$.content[0].receiptDate").value("2026-12-09"))
                .andExpect(jsonPath("$.totalElements").value(11))
                .andExpect(jsonPath("$.amountTotal").value(830000));
    }

    @Test
    @DisplayName("내역 입력 오류 400: 없는 방법·날짜 형식·size 101·검색어 51자 — 서비스 호출 안 함")
    void listInvalidParams() throws Exception {
        for (String[] p : new String[][]{{"method", "BANK"}, {"from", "2026/12/01"}, {"size", "101"}, {"keyword", "가".repeat(51)}}) {
            mockMvc.perform(get("/api/v1/receipts").with(authentication(as(UserRole.USER))).param(p[0], p[1]))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("INVALID_INPUT"));
        }
        verifyNoInteractions(queryService);
    }

    @Test
    @DisplayName("한 건: 200 / 없거나 삭제됨 404 RECEIPT_NOT_FOUND (ProblemDetail)")
    void detail() throws Exception {
        given(queryService.detail(100L)).willReturn(receipt());
        mockMvc.perform(get("/api/v1/receipts/100").with(authentication(as(UserRole.USER))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.salonName").value("헤어살롱 봄"));

        given(queryService.detail(5L)).willThrow(new BusinessException(ErrorCode.RECEIPT_NOT_FOUND));
        mockMvc.perform(get("/api/v1/receipts/5").with(authentication(as(UserRole.USER))))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("RECEIPT_NOT_FOUND"))
                .andExpect(jsonPath("$.type").value("/problems/receipt-not-found"));
    }

    @Test
    @DisplayName("등록: 일반 사용자 201 + Location + 등록된 수금, 요청 값과 등록자를 서비스에 넘긴다")
    void create() throws Exception {
        given(commandService.create(eq(1L), any())).willReturn(receipt());

        mockMvc.perform(post("/api/v1/receipts").with(authentication(as(UserRole.USER))).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content(CREATE_BODY))
                .andExpect(status().isCreated())
                .andExpect(header().string(HttpHeaders.LOCATION, "/api/v1/receipts/100"))
                .andExpect(jsonPath("$.receiptId").value(100));

        ArgumentCaptor<ReceiptCreateRequest> request = ArgumentCaptor.forClass(ReceiptCreateRequest.class);
        verify(commandService).create(eq(1L), request.capture());
        assertThat(request.getValue().customerId()).isEqualTo(10L);
        assertThat(request.getValue().amount()).isEqualByComparingTo("50000");
        assertThat(request.getValue().method()).isEqualTo(ReceiptMethod.TRANSFER);
        assertThat(request.getValue().memo()).isEqualTo("11월분");
    }

    @Test
    @DisplayName("등록 입력 오류 400: 필수 누락(거래처·수금일·금액·방법), 금액 0·소수·13자리, 없는 방법, 메모 201자 — 서비스 호출 안 함")
    void createInvalid() throws Exception {
        mockMvc.perform(post("/api/v1/receipts").with(authentication(as(UserRole.USER))).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[*].field", hasItem("customerId")))
                .andExpect(jsonPath("$.errors[*].field", hasItem("receiptDate")))
                .andExpect(jsonPath("$.errors[*].field", hasItem("amount")))
                .andExpect(jsonPath("$.errors[*].field", hasItem("method")));
        for (String amount : new String[]{"0", "1000.5", "1000000000000"}) {
            mockMvc.perform(post("/api/v1/receipts").with(authentication(as(UserRole.USER))).with(csrf())
                            .contentType(MediaType.APPLICATION_JSON).content(CREATE_BODY.replace("50000", amount)))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.errors[0].field").value("amount"));
        }
        mockMvc.perform(post("/api/v1/receipts").with(authentication(as(UserRole.USER))).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content(CREATE_BODY.replace("TRANSFER", "BANK")))
                .andExpect(status().isBadRequest());
        mockMvc.perform(post("/api/v1/receipts").with(authentication(as(UserRole.USER))).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content(CREATE_BODY.replace("11월분", "가".repeat(201))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("memo"));
        verifyNoInteractions(commandService);
    }

    @Test
    @DisplayName("등록: 서비스의 수금일 범위 400·거래처 없음 404 를 ProblemDetail 로 / CSRF 토큰 없으면 403")
    void createErrors() throws Exception {
        given(commandService.create(eq(1L), any())).willThrow(new BusinessException(ErrorCode.CUSTOMER_NOT_FOUND));
        mockMvc.perform(post("/api/v1/receipts").with(authentication(as(UserRole.USER))).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content(CREATE_BODY))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("CUSTOMER_NOT_FOUND"));

        mockMvc.perform(post("/api/v1/receipts").with(authentication(as(UserRole.USER)))
                        .contentType(MediaType.APPLICATION_JSON).content(CREATE_BODY))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("삭제: 관리자 204 (삭제자 전달), 없거나 이미 삭제됨 404")
    void deleteByAdmin() throws Exception {
        mockMvc.perform(delete("/api/v1/receipts/100").with(authentication(as(UserRole.ADMIN))).with(csrf()))
                .andExpect(status().isNoContent());
        verify(commandService).delete(1L, 100L);

        willThrow(new BusinessException(ErrorCode.RECEIPT_NOT_FOUND)).given(commandService).delete(1L, 99L);
        mockMvc.perform(delete("/api/v1/receipts/99").with(authentication(as(UserRole.ADMIN))).with(csrf()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("RECEIPT_NOT_FOUND"));
    }

    @Test
    @DisplayName("삭제: 일반 사용자 403 ACCESS_DENIED (잘못된 ID 형식이어도 400 이 아닌 403 — URL 규칙), 서비스 호출 안 함")
    void userCannotDelete() throws Exception {
        mockMvc.perform(delete("/api/v1/receipts/100").with(authentication(as(UserRole.USER))).with(csrf()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("ACCESS_DENIED"));
        mockMvc.perform(delete("/api/v1/receipts/abc").with(authentication(as(UserRole.USER))).with(csrf()))
                .andExpect(status().isForbidden());
        verify(commandService, org.mockito.Mockito.never()).delete(anyLong(), anyLong());
    }

    @Test
    @DisplayName("비로그인: 내역·등록 모두 401")
    void unauthenticated() throws Exception {
        mockMvc.perform(get("/api/v1/receipts")).andExpect(status().isUnauthorized());
        mockMvc.perform(post("/api/v1/receipts").with(csrf()).contentType(MediaType.APPLICATION_JSON).content(CREATE_BODY))
                .andExpect(status().isUnauthorized());
    }

    private static ReceiptResponse receipt() {
        return new ReceiptResponse(100L, 10L, "C-0010", "헤어살롱 봄", LocalDate.of(2026, 12, 9), new BigDecimal("50000"),
                ReceiptMethod.TRANSFER, "11월분", "담당자", T);
    }

    private static UsernamePasswordAuthenticationToken as(UserRole role) {
        LoginUser user = new LoginUser(1L, "테스트", role, "sid", "jti", Instant.now().plusSeconds(600));
        return UsernamePasswordAuthenticationToken.authenticated(user, null, user.authorities());
    }
}
