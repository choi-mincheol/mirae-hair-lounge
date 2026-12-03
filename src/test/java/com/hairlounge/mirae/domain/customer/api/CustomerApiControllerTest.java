package com.hairlounge.mirae.domain.customer.api;

import com.hairlounge.mirae.domain.auth.service.AuthCookieWriter;
import com.hairlounge.mirae.domain.auth.service.AuthSessionService;
import com.hairlounge.mirae.domain.customer.domain.CustomerStatus;
import com.hairlounge.mirae.domain.customer.dto.CustomerCreateRequest;
import com.hairlounge.mirae.domain.customer.dto.CustomerResponse;
import com.hairlounge.mirae.domain.customer.dto.CustomerStatusRequest;
import com.hairlounge.mirae.domain.customer.dto.CustomerUpdateRequest;
import com.hairlounge.mirae.domain.customer.dto.CustomerSummaryResponse;
import com.hairlounge.mirae.domain.customer.service.CustomerCommandService;
import com.hairlounge.mirae.domain.customer.service.CustomerQueryService;
import com.hairlounge.mirae.domain.user.domain.UserRole;
import com.hairlounge.mirae.global.common.PageRequest;
import com.hairlounge.mirae.global.common.PageResponse;
import com.hairlounge.mirae.global.config.AuthConfig;
import com.hairlounge.mirae.global.config.SecurityConfig;
import com.hairlounge.mirae.global.error.BusinessException;
import com.hairlounge.mirae.global.error.ErrorCode;
import com.hairlounge.mirae.global.security.LoginUser;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasItem;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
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
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * {@link CustomerApiController} 테스트 — 목록·상세·등록(T04-01), 수정·상태 변경·삭제(T04-02), 권한, 입력 검증, 개인정보 마스킹.
 * ({@code @WebMvcTest} + 실제 SecurityConfig — 서비스는 Mock)
 */
@WebMvcTest(CustomerApiController.class)
@Import({SecurityConfig.class, AuthConfig.class, AuthCookieWriter.class})
class CustomerApiControllerTest {

    private static final OffsetDateTime T = OffsetDateTime.of(2026, 12, 3, 10, 0, 0, 0, ZoneOffset.ofHours(9));
    private static final String CREATE_BODY = """
            {"salonName":"헤어살롱 봄","ownerName":"김민희","ownerPhone":"010-1234-5678","salonTel":"031-123-4567",
             "businessNo":"123-45-67890","zipCode":"16455","address":"수원시","region":"수원"}""";

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private CustomerQueryService queryService;
    @MockitoBean
    private CustomerCommandService commandService;
    @MockitoBean
    private AuthSessionService authSessionService;

    // ===== 조회 =====

    @Test
    @DisplayName("목록: 일반 사용자도 200, 조건·페이지·정렬을 서비스에 그대로, 응답은 마스킹된 값 (시나리오 3)")
    void list() throws Exception {
        given(queryService.search(eq("봄"), eq("수원"), eq(CustomerStatus.ACTIVE), eq(new PageRequest(1, 10)), eq("salonName,desc")))
                .willReturn(PageResponse.of(List.of(new CustomerSummaryResponse(1L, "C-0001", "헤어살롱 봄", "김*희",
                        "010-****-5678", "031-123-4567", "수원", CustomerStatus.ACTIVE)), new PageRequest(1, 10), 11));

        mockMvc.perform(get("/api/v1/customers").with(authentication(as(UserRole.USER)))
                        .param("keyword", "봄").param("region", "수원").param("status", "ACTIVE")
                        .param("page", "1").param("size", "10").param("sort", "salonName,desc"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].customerCode").value("C-0001"))
                .andExpect(jsonPath("$.content[0].ownerName").value("김*희"))
                .andExpect(jsonPath("$.content[0].ownerPhone").value("010-****-5678"))
                .andExpect(jsonPath("$.content[0].salonTel").value("031-123-4567"))
                .andExpect(jsonPath("$.content[0].status").value("ACTIVE"))
                .andExpect(jsonPath("$.totalElements").value(11))
                .andExpect(jsonPath("$.totalPages").value(2));
    }

    @Test
    @DisplayName("목록 입력 오류 400: 없는 상태 값, size 101, page -1, 검색어 51자, 지역 31자 — 서비스 호출 안 함")
    void listInvalidParams() throws Exception {
        mockMvc.perform(get("/api/v1/customers").with(authentication(as(UserRole.USER))).param("status", "DELETED"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_INPUT"));
        mockMvc.perform(get("/api/v1/customers").with(authentication(as(UserRole.USER))).param("size", "101"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/v1/customers").with(authentication(as(UserRole.USER))).param("page", "-1"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/v1/customers").with(authentication(as(UserRole.USER))).param("keyword", "가".repeat(51)))
                .andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/v1/customers").with(authentication(as(UserRole.USER))).param("region", "가".repeat(31)))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(queryService);
    }

    @Test
    @DisplayName("상세: 기본은 마스킹 요청(unmask=false), 조회자 ID 를 서비스에 넘긴다")
    void detailMaskedByDefault() throws Exception {
        given(queryService.detail(1L, 5L, false)).willReturn(detail("010-****-5678", true));

        mockMvc.perform(get("/api/v1/customers/5").with(authentication(as(UserRole.USER))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.ownerPhone").value("010-****-5678"))
                .andExpect(jsonPath("$.ownerPhoneMasked").value(true))
                .andExpect(jsonPath("$.businessNo").value("123-45-67890"));
    }

    @Test
    @DisplayName("상세 원문: unmask=true 면 서비스에 원문 요청 (일반 사용자도 가능 — 2026-12-03 결정)")
    void detailUnmask() throws Exception {
        given(queryService.detail(1L, 5L, true)).willReturn(detail("010-1234-5678", false));

        mockMvc.perform(get("/api/v1/customers/5").param("unmask", "true").with(authentication(as(UserRole.USER))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.ownerPhone").value("010-1234-5678"))
                .andExpect(jsonPath("$.ownerPhoneMasked").value(false));
    }

    @Test
    @DisplayName("상세: 없는 거래처 404 CUSTOMER_NOT_FOUND (ProblemDetail), 숫자가 아닌 ID 400")
    void detailNotFound() throws Exception {
        given(queryService.detail(anyLong(), eq(99L), anyBoolean())).willThrow(new BusinessException(ErrorCode.CUSTOMER_NOT_FOUND));

        mockMvc.perform(get("/api/v1/customers/99").with(authentication(as(UserRole.USER))))
                .andExpect(status().isNotFound())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.code").value("CUSTOMER_NOT_FOUND"));
        mockMvc.perform(get("/api/v1/customers/abc").with(authentication(as(UserRole.USER))))
                .andExpect(status().isBadRequest());
    }

    // ===== 등록 =====

    @Test
    @DisplayName("등록: 일반 사용자도 201 + Location + 상세, 요청 본문·등록자를 서비스에 그대로 (시나리오 1)")
    void create() throws Exception {
        given(commandService.create(eq(1L), any())).willReturn(detail("010-****-5678", true));

        mockMvc.perform(post("/api/v1/customers").with(authentication(as(UserRole.USER))).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content(CREATE_BODY))
                .andExpect(status().isCreated())
                .andExpect(header().string(HttpHeaders.LOCATION, "/api/v1/customers/5"))
                .andExpect(jsonPath("$.customerCode").value("C-0001"))
                .andExpect(jsonPath("$.ownerPhone").value("010-****-5678"));

        ArgumentCaptor<CustomerCreateRequest> request = ArgumentCaptor.forClass(CustomerCreateRequest.class);
        verify(commandService).create(eq(1L), request.capture());
        assertThat(request.getValue().salonName()).isEqualTo("헤어살롱 봄");
        assertThat(request.getValue().ownerPhone()).isEqualTo("010-1234-5678");
        assertThat(request.getValue().businessNo()).isEqualTo("123-45-67890");
    }

    @Test
    @DisplayName("등록: 하이픈 없는 번호·빈 문자열도 받는다 (빈 값은 입력 안 함)")
    void createAcceptsDigitsAndBlank() throws Exception {
        given(commandService.create(eq(1L), any())).willReturn(detail(null, false));

        mockMvc.perform(post("/api/v1/customers").with(authentication(as(UserRole.ADMIN))).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"salonName":"봄","ownerPhone":"01012345678","salonTel":"021234567","businessNo":"1234567890",
                                 "zipCode":""}"""))
                .andExpect(status().isCreated());
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {
            "{\"salonName\":\"\"}",
            "{\"salonName\":\"   \"}",
            "{\"ownerName\":\"김민희\"}",
            "{\"salonName\":\"봄\",\"businessNo\":\"123-45-6789\"}",
            "{\"salonName\":\"봄\",\"businessNo\":\"12345678901\"}",
            "{\"salonName\":\"봄\",\"businessNo\":\"abc-de-fghij\"}",
            "{\"salonName\":\"봄\",\"ownerPhone\":\"02-123-4567\"}",
            "{\"salonName\":\"봄\",\"ownerPhone\":\"010-12-5678\"}",
            "{\"salonName\":\"봄\",\"salonTel\":\"1588-1234\"}",
            "{\"salonName\":\"봄\",\"salonTel\":\"0505-1234-5678\"}",
            "{\"salonName\":\"봄\",\"zipCode\":\"1234\"}"})
    @DisplayName("등록 입력 오류 400 INVALID_INPUT: 상호 없음·공백, 사업자번호·휴대폰·매장 전화·우편번호 형식 (시나리오 2)")
    void createInvalid(String body) throws Exception {
        mockMvc.perform(post("/api/v1/customers").with(authentication(as(UserRole.USER))).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_INPUT"));
        verifyNoInteractions(commandService);
    }

    @Test
    @DisplayName("등록 입력 오류: 항목별 사유가 errors[] 에 담기고, 입력값(번호)은 담지 않는다")
    void createInvalidErrorsField() throws Exception {
        mockMvc.perform(post("/api/v1/customers").with(authentication(as(UserRole.USER))).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"salonName\":\"봄\",\"businessNo\":\"999-99-9999\",\"memo\":\"" + "가".repeat(1001) + "\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[*].field", hasItem("businessNo")))
                .andExpect(jsonPath("$.errors[*].field", hasItem("memo")))
                .andExpect(content().string(org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString("999-99-9999"))));
    }

    @Test
    @DisplayName("등록: 사업자번호 중복 → 409 BUSINESS_NO_DUPLICATED")
    void createDuplicate() throws Exception {
        given(commandService.create(eq(1L), any())).willThrow(new BusinessException(ErrorCode.BUSINESS_NO_DUPLICATED));

        mockMvc.perform(post("/api/v1/customers").with(authentication(as(UserRole.USER))).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content(CREATE_BODY))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("BUSINESS_NO_DUPLICATED"));
    }

    // ===== 수정 · 상태 변경 · 삭제 (T04-02) =====

    @Test
    @DisplayName("수정: 일반 사용자도 200 + 갱신된 상세, 본문·대상·수정자를 서비스에 그대로")
    void update() throws Exception {
        given(commandService.update(eq(1L), eq(5L), any())).willReturn(detail("010-****-5678", true));

        mockMvc.perform(put("/api/v1/customers/5").with(authentication(as(UserRole.USER))).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content(CREATE_BODY))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.customerId").value(5))
                .andExpect(jsonPath("$.ownerPhone").value("010-****-5678"));

        ArgumentCaptor<CustomerUpdateRequest> request = ArgumentCaptor.forClass(CustomerUpdateRequest.class);
        verify(commandService).update(eq(1L), eq(5L), request.capture());
        assertThat(request.getValue().salonName()).isEqualTo("헤어살롱 봄");
        assertThat(request.getValue().businessNo()).isEqualTo("123-45-67890");
    }

    @Test
    @DisplayName("수정 오류: 상호 없음·형식 오류 400(서비스 호출 안 함), 없는 거래처 404, 사업자번호 중복 409")
    void updateErrors() throws Exception {
        mockMvc.perform(put("/api/v1/customers/5").with(authentication(as(UserRole.USER))).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"salonName\":\" \",\"ownerPhone\":\"02-123-4567\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[*].field", hasItem("salonName")))
                .andExpect(jsonPath("$.errors[*].field", hasItem("ownerPhone")));
        verifyNoInteractions(commandService);

        willThrow(new BusinessException(ErrorCode.CUSTOMER_NOT_FOUND)).given(commandService).update(eq(1L), eq(99L), any());
        mockMvc.perform(put("/api/v1/customers/99").with(authentication(as(UserRole.USER))).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content(CREATE_BODY))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("CUSTOMER_NOT_FOUND"));

        willThrow(new BusinessException(ErrorCode.BUSINESS_NO_DUPLICATED)).given(commandService).update(eq(1L), eq(6L), any());
        mockMvc.perform(put("/api/v1/customers/6").with(authentication(as(UserRole.USER))).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content(CREATE_BODY))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("BUSINESS_NO_DUPLICATED"));
    }

    @Test
    @DisplayName("상태 변경: 관리자 200 + 상세, 상태 없음·없는 상태 값 400")
    void changeStatusByAdmin() throws Exception {
        given(commandService.changeStatus(1L, 5L, new CustomerStatusRequest(CustomerStatus.INACTIVE)))
                .willReturn(detail(null, false));

        mockMvc.perform(patch("/api/v1/customers/5").with(authentication(as(UserRole.ADMIN))).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"INACTIVE\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.customerId").value(5));
        mockMvc.perform(patch("/api/v1/customers/5").with(authentication(as(UserRole.ADMIN))).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("status"));
        mockMvc.perform(patch("/api/v1/customers/5").with(authentication(as(UserRole.ADMIN))).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"DELETED\"}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("삭제: 관리자 204, 없는 거래처 404")
    void deleteByAdmin() throws Exception {
        mockMvc.perform(delete("/api/v1/customers/5").with(authentication(as(UserRole.ADMIN))).with(csrf()))
                .andExpect(status().isNoContent());
        verify(commandService).delete(1L, 5L);

        willThrow(new BusinessException(ErrorCode.CUSTOMER_NOT_FOUND)).given(commandService).delete(1L, 99L);
        mockMvc.perform(delete("/api/v1/customers/99").with(authentication(as(UserRole.ADMIN))).with(csrf()))
                .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("일반 사용자 비활성 처리·삭제 → 403 ACCESS_DENIED, 서비스 호출 안 함 (시나리오 5)")
    void userCannotChangeStatusOrDelete() throws Exception {
        mockMvc.perform(patch("/api/v1/customers/5").with(authentication(as(UserRole.USER))).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"INACTIVE\"}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("ACCESS_DENIED"));
        mockMvc.perform(delete("/api/v1/customers/5").with(authentication(as(UserRole.USER))).with(csrf()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("ACCESS_DENIED"));
        verifyNoInteractions(commandService);
    }

    // ===== 권한 · CSRF =====

    @Test
    @DisplayName("비로그인: 목록·상세·등록·수정·삭제 모두 401 — 서비스 호출 안 함")
    void unauthenticated() throws Exception {
        mockMvc.perform(get("/api/v1/customers")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/v1/customers/5")).andExpect(status().isUnauthorized());
        mockMvc.perform(post("/api/v1/customers").with(csrf()).contentType(MediaType.APPLICATION_JSON).content(CREATE_BODY))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(put("/api/v1/customers/5").with(csrf()).contentType(MediaType.APPLICATION_JSON).content(CREATE_BODY))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(delete("/api/v1/customers/5").with(csrf())).andExpect(status().isUnauthorized());
        verifyNoInteractions(queryService, commandService);
    }

    @Test
    @DisplayName("CSRF 토큰 없는 등록 → 403, 서비스 호출 안 함")
    void createWithoutCsrf() throws Exception {
        mockMvc.perform(post("/api/v1/customers").with(authentication(as(UserRole.USER)))
                        .contentType(MediaType.APPLICATION_JSON).content(CREATE_BODY))
                .andExpect(status().isForbidden());
        verifyNoInteractions(commandService);
    }

    // ===== 도우미 =====

    private static CustomerResponse detail(String ownerPhone, boolean masked) {
        return new CustomerResponse(5L, "C-0001", "헤어살롱 봄", "김민희", ownerPhone, masked, "031-123-4567",
                "123-45-67890", "16455", "수원시", null, "수원", CustomerStatus.ACTIVE, null, T, T);
    }

    private static UsernamePasswordAuthenticationToken as(UserRole role) {
        LoginUser user = new LoginUser(1L, "테스트", role, "sid", "jti", Instant.now().plusSeconds(600));
        return UsernamePasswordAuthenticationToken.authenticated(user, null, user.authorities());
    }
}
