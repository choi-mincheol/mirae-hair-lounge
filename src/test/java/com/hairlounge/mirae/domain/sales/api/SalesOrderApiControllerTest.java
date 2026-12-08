package com.hairlounge.mirae.domain.sales.api;

import com.hairlounge.mirae.domain.auth.service.AuthCookieWriter;
import com.hairlounge.mirae.domain.auth.service.AuthSessionService;
import com.hairlounge.mirae.domain.sales.domain.SalesOrderStatus;
import com.hairlounge.mirae.domain.sales.dto.SalesOrderCreateRequest;
import com.hairlounge.mirae.domain.sales.dto.SalesOrderItemResponse;
import com.hairlounge.mirae.domain.sales.dto.SalesOrderPageResponse;
import com.hairlounge.mirae.domain.sales.dto.SalesOrderResponse;
import com.hairlounge.mirae.domain.sales.dto.SalesOrderStatusRequest;
import com.hairlounge.mirae.domain.sales.dto.SalesOrderSummaryResponse;
import com.hairlounge.mirae.domain.sales.dto.SalesOrderUpdateRequest;
import com.hairlounge.mirae.domain.sales.service.SalesOrderCommandService;
import com.hairlounge.mirae.domain.sales.service.SalesOrderQueryService;
import com.hairlounge.mirae.global.common.PageRequest;
import com.hairlounge.mirae.domain.user.domain.UserRole;
import com.hairlounge.mirae.global.config.AuthConfig;
import com.hairlounge.mirae.global.config.SecurityConfig;
import com.hairlounge.mirae.global.error.BusinessException;
import com.hairlounge.mirae.global.error.ErrorCode;
import com.hairlounge.mirae.global.error.FieldErrorDetail;
import com.hairlounge.mirae.global.security.LoginUser;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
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
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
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
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * {@link SalesOrderApiController} 테스트 — 판매 등록 201 + Location, 입력 검증, 권한·CSRF, 업무 오류 형식 (T06-01),
 * 목록(합계 포함)·상세·수정·삭제 (T06-02), 확정·취소 PATCH (T06-03).
 * ({@code @WebMvcTest} + 실제 SecurityConfig — 서비스는 Mock)
 */
@WebMvcTest(SalesOrderApiController.class)
@Import({SecurityConfig.class, AuthConfig.class, AuthCookieWriter.class})
class SalesOrderApiControllerTest {

    private static final String URL = "/api/v1/sales-orders";
    private static final String VALID_BODY = """
            {"customerId":3,"orderDate":"2026-12-08","memo":"오후 납품",
             "items":[{"skuId":15,"quantity":10,"unitPrice":null},{"skuId":22,"quantity":3,"unitPrice":85000}]}""";

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private SalesOrderCommandService commandService;
    @MockitoBean
    private SalesOrderQueryService queryService;
    @MockitoBean
    private AuthSessionService authSessionService;

    @Test
    @DisplayName("등록: 일반 사용자도 201 + Location /api/v1/sales-orders/{id} + 판매번호·상태·서버 계산 금액·품목, 등록자는 로그인 사용자")
    void create() throws Exception {
        given(commandService.create(eq(1L), any())).willReturn(created());

        mockMvc.perform(post(URL).with(csrf()).with(authentication(as(UserRole.USER)))
                        .contentType(MediaType.APPLICATION_JSON).content(VALID_BODY))
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", "/api/v1/sales-orders/101"))
                .andExpect(jsonPath("$.orderId").value(101))
                .andExpect(jsonPath("$.orderNo").value("SO-20261208-0003"))
                .andExpect(jsonPath("$.status").value("DRAFT"))
                .andExpect(jsonPath("$.customerCode").value("C-0003"))
                .andExpect(jsonPath("$.salonName").value("헤어살롱 봄"))
                .andExpect(jsonPath("$.orderDate").value("2026-12-08"))
                .andExpect(jsonPath("$.totalAmount").value(345000))
                .andExpect(jsonPath("$.supplyAmount").value(313636))
                .andExpect(jsonPath("$.vatAmount").value(31364))
                .andExpect(jsonPath("$.items[1].lineNo").value(2))
                .andExpect(jsonPath("$.items[1].basePrice").value(89000))
                .andExpect(jsonPath("$.items[1].unitPrice").value(85000))
                .andExpect(jsonPath("$.items[1].amount").value(255000));

        ArgumentCaptor<SalesOrderCreateRequest> request = ArgumentCaptor.forClass(SalesOrderCreateRequest.class);
        verify(commandService).create(eq(1L), request.capture());
        assertThat(request.getValue().customerId()).isEqualTo(3L);
        assertThat(request.getValue().orderDate()).isEqualTo(LocalDate.of(2026, 12, 8));
        assertThat(request.getValue().items()).hasSize(2);
        assertThat(request.getValue().items().get(0).unitPrice()).isNull();
        assertThat(request.getValue().items().get(1).unitPrice()).isEqualByComparingTo("85000");
    }

    @Test
    @DisplayName("입력 검증 400 INVALID_INPUT + errors[]: 거래처·판매일·품목 누락, 품목 0줄·101줄, 수량 0·100,000, 단가 음수·1억 초과·소수, 빈 품목 줄 — 서비스 호출 안 함")
    void validation() throws Exception {
        String[][] cases = {
                {"{\"orderDate\":\"2026-12-08\",\"items\":[{\"skuId\":15,\"quantity\":1}]}", "customerId"},
                {"{\"customerId\":3,\"items\":[{\"skuId\":15,\"quantity\":1}]}", "orderDate"},
                {"{\"customerId\":3,\"orderDate\":\"2026-12-08\"}", "items"},
                {"{\"customerId\":3,\"orderDate\":\"2026-12-08\",\"items\":[]}", "items"},
                {"{\"customerId\":3,\"orderDate\":\"2026-12-08\",\"items\":[{\"quantity\":1}]}", "items[0].skuId"},
                {"{\"customerId\":3,\"orderDate\":\"2026-12-08\",\"items\":[{\"skuId\":15,\"quantity\":0}]}", "items[0].quantity"},
                {"{\"customerId\":3,\"orderDate\":\"2026-12-08\",\"items\":[{\"skuId\":15,\"quantity\":100000}]}", "items[0].quantity"},
                {"{\"customerId\":3,\"orderDate\":\"2026-12-08\",\"items\":[{\"skuId\":15,\"quantity\":1,\"unitPrice\":-1}]}", "items[0].unitPrice"},
                {"{\"customerId\":3,\"orderDate\":\"2026-12-08\",\"items\":[{\"skuId\":15,\"quantity\":1,\"unitPrice\":100000001}]}", "items[0].unitPrice"},
                {"{\"customerId\":3,\"orderDate\":\"2026-12-08\",\"items\":[{\"skuId\":15,\"quantity\":1,\"unitPrice\":9000.5}]}", "items[0].unitPrice"},
                {"{\"customerId\":3,\"orderDate\":\"2026-12-08\",\"items\":[null]}", "items[0]"},
                {"{\"customerId\":3,\"orderDate\":\"2026-12-08\",\"memo\":\"" + "가".repeat(501) + "\",\"items\":[{\"skuId\":15,\"quantity\":1}]}", "memo"},
                {"{\"customerId\":3,\"orderDate\":\"2026-12-08\",\"items\":[" + "{\"skuId\":15,\"quantity\":1},".repeat(100)
                        + "{\"skuId\":15,\"quantity\":1}]}", "items"},
        };
        for (String[] c : cases) {
            mockMvc.perform(post(URL).with(csrf()).with(authentication(as(UserRole.USER)))
                            .contentType(MediaType.APPLICATION_JSON).content(c[0]))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("INVALID_INPUT"))
                    .andExpect(jsonPath("$.errors[0].field").value(c[1]));
        }
        mockMvc.perform(post(URL).with(csrf()).with(authentication(as(UserRole.USER)))
                        .contentType(MediaType.APPLICATION_JSON).content(VALID_BODY.replace("2026-12-08", "2026/12/08")))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(commandService);
    }

    @Test
    @DisplayName("업무 오류는 ProblemDetail 로 — 404 옵션 없음(errors 에 줄 위치), 409 비활성 거래처·판매중지 옵션")
    void businessErrors() throws Exception {
        given(commandService.create(anyLong(), any()))
                .willThrow(new BusinessException(ErrorCode.PRODUCT_SKU_NOT_FOUND, "판매할 수 없는 옵션이 있습니다. 품목을 확인해 주세요.",
                        List.of(new FieldErrorDetail("items[1].skuId", "없거나 삭제된 옵션입니다."))))
                .willThrow(new BusinessException(ErrorCode.CUSTOMER_INACTIVE))
                .willThrow(new BusinessException(ErrorCode.PRODUCT_SKU_STOPPED, null,
                        List.of(new FieldErrorDetail("items[0].skuId", "판매중지된 옵션입니다. (OLD-001-01)"))));

        mockMvc.perform(post(URL).with(csrf()).with(authentication(as(UserRole.USER))).contentType(MediaType.APPLICATION_JSON).content(VALID_BODY))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("PRODUCT_SKU_NOT_FOUND"))
                .andExpect(jsonPath("$.errors[0].field").value("items[1].skuId"));
        mockMvc.perform(post(URL).with(csrf()).with(authentication(as(UserRole.USER))).contentType(MediaType.APPLICATION_JSON).content(VALID_BODY))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CUSTOMER_INACTIVE"))
                .andExpect(jsonPath("$.type").value("/problems/customer-inactive"));
        mockMvc.perform(post(URL).with(csrf()).with(authentication(as(UserRole.USER))).contentType(MediaType.APPLICATION_JSON).content(VALID_BODY))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("PRODUCT_SKU_STOPPED"))
                .andExpect(jsonPath("$.errors[0].reason").value("판매중지된 옵션입니다. (OLD-001-01)"));
    }

    @Test
    @DisplayName("비로그인 401 / CSRF 토큰 없음 403 — 서비스 호출 안 함")
    void anonymousAndCsrf() throws Exception {
        mockMvc.perform(post(URL).with(csrf()).contentType(MediaType.APPLICATION_JSON).content(VALID_BODY))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(post(URL).with(authentication(as(UserRole.ADMIN))).contentType(MediaType.APPLICATION_JSON).content(VALID_BODY))
                .andExpect(status().isForbidden());
        verifyNoInteractions(commandService);
    }

    // ===== 목록 · 상세 (T06-02) =====

    @Test
    @DisplayName("목록: 조건·페이지·정렬을 서비스에 넘기고, 공통 페이지 응답 + 확정 합계·임시 저장 합계를 돌려준다")
    void list() throws Exception {
        SalesOrderSummaryResponse row = new SalesOrderSummaryResponse(101L, "SO-20261208-0003", LocalDate.of(2026, 12, 8),
                SalesOrderStatus.CONFIRMED, 3L, "C-0003", "헤어살롱 봄", new BigDecimal("345000"), 2, "홍길동",
                OffsetDateTime.of(2026, 12, 8, 1, 0, 0, 0, ZoneOffset.UTC));
        given(queryService.search(any(), any(), any(), any(), any(), any(), any())).willReturn(new SalesOrderPageResponse(
                List.of(row), 1, 10, 11, 2, new BigDecimal("1250000"), new BigDecimal("90000")));

        mockMvc.perform(get(URL).with(authentication(as(UserRole.USER)))
                        .param("keyword", "봄").param("customerId", "3").param("status", "CONFIRMED")
                        .param("from", "2026-12-01").param("to", "2026-12-31")
                        .param("page", "1").param("size", "10").param("sort", "totalAmount,desc"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].orderNo").value("SO-20261208-0003"))
                .andExpect(jsonPath("$.content[0].itemCount").value(2))
                .andExpect(jsonPath("$.content[0].createdByName").value("홍길동"))
                .andExpect(jsonPath("$.page").value(1))
                .andExpect(jsonPath("$.size").value(10))
                .andExpect(jsonPath("$.totalElements").value(11))
                .andExpect(jsonPath("$.totalPages").value(2))
                .andExpect(jsonPath("$.confirmedTotal").value(1250000))
                .andExpect(jsonPath("$.draftTotal").value(90000));
        verify(queryService).search("봄", 3L, SalesOrderStatus.CONFIRMED, LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 31),
                new PageRequest(1, 10), "totalAmount,desc");
    }

    @Test
    @DisplayName("목록 조건 없음 → 기본 page 0·size 20, 나머지 null 로 서비스 호출")
    void listDefaults() throws Exception {
        given(queryService.search(any(), any(), any(), any(), any(), any(), any())).willReturn(
                new SalesOrderPageResponse(List.of(), 0, 20, 0, 0, BigDecimal.ZERO, BigDecimal.ZERO));

        mockMvc.perform(get(URL).with(authentication(as(UserRole.USER))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content").isEmpty())
                .andExpect(jsonPath("$.confirmedTotal").value(0));
        verify(queryService).search(isNull(), isNull(), isNull(), isNull(), isNull(), eq(new PageRequest(0, 20)), isNull());
    }

    @Test
    @DisplayName("목록 입력 오류 400: 없는 상태값, 날짜 형식, size 101, page −1, 검색어 51자 — 서비스 호출 안 함")
    void listValidation() throws Exception {
        String[][] params = {{"status", "DONE"}, {"from", "2026/12/01"}, {"size", "101"}, {"page", "-1"}, {"keyword", "가".repeat(51)},
                {"customerId", "abc"}};
        for (String[] p : params) {
            mockMvc.perform(get(URL).with(authentication(as(UserRole.USER))).param(p[0], p[1]))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("INVALID_INPUT"));
        }
        verifyNoInteractions(queryService);
    }

    @Test
    @DisplayName("상세: 200 + 처리자·품목 / 없으면 404 SALES_ORDER_NOT_FOUND")
    void detail() throws Exception {
        given(queryService.detail(101L)).willReturn(created());
        given(queryService.detail(999L)).willThrow(new BusinessException(ErrorCode.SALES_ORDER_NOT_FOUND));

        mockMvc.perform(get(URL + "/101").with(authentication(as(UserRole.USER))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.orderNo").value("SO-20261208-0003"))
                .andExpect(jsonPath("$.createdByName").value("홍길동"))
                .andExpect(jsonPath("$.confirmedAt").doesNotExist())
                .andExpect(jsonPath("$.items.length()").value(2));
        mockMvc.perform(get(URL + "/999").with(authentication(as(UserRole.USER))))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("SALES_ORDER_NOT_FOUND"));
    }

    // ===== 수정 · 삭제 (T06-02) =====

    @Test
    @DisplayName("수정: 일반 사용자도 200 + 수정된 상세, 수정자는 로그인 사용자 / 확정 건 409 INVALID_ORDER_STATUS")
    void update() throws Exception {
        given(commandService.update(eq(1L), eq(101L), any())).willReturn(created());
        given(commandService.update(eq(1L), eq(102L), any()))
                .willThrow(new BusinessException(ErrorCode.INVALID_ORDER_STATUS, "확정·취소된 판매는 수정할 수 없습니다."));

        mockMvc.perform(put(URL + "/101").with(csrf()).with(authentication(as(UserRole.USER)))
                        .contentType(MediaType.APPLICATION_JSON).content(VALID_BODY))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.orderId").value(101));
        ArgumentCaptor<SalesOrderUpdateRequest> request = ArgumentCaptor.forClass(SalesOrderUpdateRequest.class);
        verify(commandService).update(eq(1L), eq(101L), request.capture());
        assertThat(request.getValue().customerId()).isEqualTo(3L);
        assertThat(request.getValue().items()).hasSize(2);

        mockMvc.perform(put(URL + "/102").with(csrf()).with(authentication(as(UserRole.USER)))
                        .contentType(MediaType.APPLICATION_JSON).content(VALID_BODY))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INVALID_ORDER_STATUS"))
                .andExpect(jsonPath("$.detail").value("확정·취소된 판매는 수정할 수 없습니다."));
    }

    @Test
    @DisplayName("수정 입력 검증은 등록과 같다 — 거래처·품목 누락, 수량 0 → 400 (서비스 호출 안 함)")
    void updateValidation() throws Exception {
        String[][] cases = {
                {"{\"orderDate\":\"2026-12-08\",\"items\":[{\"skuId\":15,\"quantity\":1}]}", "customerId"},
                {"{\"customerId\":3,\"orderDate\":\"2026-12-08\",\"items\":[]}", "items"},
                {"{\"customerId\":3,\"orderDate\":\"2026-12-08\",\"items\":[{\"skuId\":15,\"quantity\":0}]}", "items[0].quantity"},
        };
        for (String[] c : cases) {
            mockMvc.perform(put(URL + "/101").with(csrf()).with(authentication(as(UserRole.USER)))
                            .contentType(MediaType.APPLICATION_JSON).content(c[0]))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.errors[0].field").value(c[1]));
        }
        verifyNoInteractions(commandService);
    }

    @Test
    @DisplayName("삭제: 204 / 확정 건 409 INVALID_ORDER_STATUS / 없는 판매 404")
    void deleteOrder() throws Exception {
        willThrow(new BusinessException(ErrorCode.INVALID_ORDER_STATUS, "확정·취소된 판매는 삭제할 수 없습니다. 확정 건은 취소해 주세요."))
                .given(commandService).delete(1L, 102L);
        willThrow(new BusinessException(ErrorCode.SALES_ORDER_NOT_FOUND)).given(commandService).delete(1L, 999L);

        mockMvc.perform(delete(URL + "/101").with(csrf()).with(authentication(as(UserRole.USER))))
                .andExpect(status().isNoContent());
        verify(commandService).delete(1L, 101L);
        mockMvc.perform(delete(URL + "/102").with(csrf()).with(authentication(as(UserRole.USER))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INVALID_ORDER_STATUS"));
        mockMvc.perform(delete(URL + "/999").with(csrf()).with(authentication(as(UserRole.USER))))
                .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("목록·상세·수정·삭제 비로그인 401 / 수정·삭제 CSRF 토큰 없음 403 — 서비스 호출 안 함")
    void anonymousAndCsrfForCrud() throws Exception {
        mockMvc.perform(get(URL)).andExpect(status().isUnauthorized());
        mockMvc.perform(get(URL + "/101")).andExpect(status().isUnauthorized());
        mockMvc.perform(put(URL + "/101").with(csrf()).contentType(MediaType.APPLICATION_JSON).content(VALID_BODY))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(delete(URL + "/101").with(csrf())).andExpect(status().isUnauthorized());
        mockMvc.perform(put(URL + "/101").with(authentication(as(UserRole.ADMIN)))
                        .contentType(MediaType.APPLICATION_JSON).content(VALID_BODY))
                .andExpect(status().isForbidden());
        mockMvc.perform(delete(URL + "/101").with(authentication(as(UserRole.ADMIN)))).andExpect(status().isForbidden());
        verifyNoInteractions(commandService, queryService);
    }

    // ===== 확정 · 취소 (T06-03) =====

    @Test
    @DisplayName("확정·취소 PATCH → 200 + 상세, 처리자·관리자 여부(일반 false·관리자 true)와 요청을 서비스에 넘긴다")
    void changeStatus() throws Exception {
        given(commandService.changeStatus(anyLong(), org.mockito.ArgumentMatchers.anyBoolean(), eq(101L), any())).willReturn(created());

        mockMvc.perform(patch(URL + "/101").with(csrf()).with(authentication(as(UserRole.USER)))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"CONFIRMED\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.orderId").value(101));
        verify(commandService).changeStatus(1L, false, 101L, new SalesOrderStatusRequest(SalesOrderStatus.CONFIRMED, null));

        mockMvc.perform(patch(URL + "/101").with(csrf()).with(authentication(as(UserRole.ADMIN)))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"CANCELED\",\"cancelReason\":\"거래처 주문 취소\"}"))
                .andExpect(status().isOk());
        verify(commandService).changeStatus(1L, true, 101L, new SalesOrderStatusRequest(SalesOrderStatus.CANCELED, "거래처 주문 취소"));
    }

    @Test
    @DisplayName("PATCH 입력 400: 상태 누락·없는 상태값·사유 201자 — 서비스 호출 안 함")
    void changeStatusValidation() throws Exception {
        String[][] cases = {
                {"{}", "status"},
                {"{\"status\":\"CANCELED\",\"cancelReason\":\"" + "가".repeat(201) + "\"}", "cancelReason"},
        };
        for (String[] c : cases) {
            mockMvc.perform(patch(URL + "/101").with(csrf()).with(authentication(as(UserRole.USER)))
                            .contentType(MediaType.APPLICATION_JSON).content(c[0]))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.errors[0].field").value(c[1]));
        }
        mockMvc.perform(patch(URL + "/101").with(csrf()).with(authentication(as(UserRole.USER)))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"DONE\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_INPUT"));
        verifyNoInteractions(commandService);
    }

    @Test
    @DisplayName("PATCH 업무 오류: 재고 부족 409(errors 에 줄 위치·요청·현재), 남의 판매 취소 403, 재취소 409")
    void changeStatusErrors() throws Exception {
        given(commandService.changeStatus(anyLong(), org.mockito.ArgumentMatchers.anyBoolean(), anyLong(), any()))
                .willThrow(new BusinessException(ErrorCode.INSUFFICIENT_STOCK, "재고가 부족한 품목이 있어 확정할 수 없습니다. 수량을 줄이거나 입고한 뒤 다시 확정해 주세요.",
                        List.of(new FieldErrorDetail("items[0].quantity", "재고 부족 — OO 염모제 6N: 요청 10개, 현재 5개"))))
                .willThrow(new BusinessException(ErrorCode.ACCESS_DENIED, "본인이 등록한 판매만 취소할 수 있습니다. 관리자에게 요청해 주세요."))
                .willThrow(new BusinessException(ErrorCode.INVALID_ORDER_STATUS, "이미 취소된 판매입니다."));
        String body = "{\"status\":\"CONFIRMED\"}";

        mockMvc.perform(patch(URL + "/101").with(csrf()).with(authentication(as(UserRole.USER))).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INSUFFICIENT_STOCK"))
                .andExpect(jsonPath("$.errors[0].field").value("items[0].quantity"))
                .andExpect(jsonPath("$.errors[0].reason").value("재고 부족 — OO 염모제 6N: 요청 10개, 현재 5개"));
        mockMvc.perform(patch(URL + "/101").with(csrf()).with(authentication(as(UserRole.USER))).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("ACCESS_DENIED"));
        mockMvc.perform(patch(URL + "/101").with(csrf()).with(authentication(as(UserRole.USER))).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("이미 취소된 판매입니다."));
    }

    @Test
    @DisplayName("PATCH 비로그인 401 / CSRF 없음 403")
    void changeStatusAnonymousAndCsrf() throws Exception {
        mockMvc.perform(patch(URL + "/101").with(csrf()).contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"CONFIRMED\"}"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(patch(URL + "/101").with(authentication(as(UserRole.ADMIN))).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"CONFIRMED\"}"))
                .andExpect(status().isForbidden());
        verifyNoInteractions(commandService);
    }

    private static SalesOrderResponse created() {
        OffsetDateTime at = OffsetDateTime.of(2026, 12, 8, 1, 0, 0, 0, ZoneOffset.UTC);
        return new SalesOrderResponse(101L, "SO-20261208-0003", SalesOrderStatus.DRAFT, 3L, "C-0003", "헤어살롱 봄",
                LocalDate.of(2026, 12, 8), new BigDecimal("345000"), new BigDecimal("313636"), new BigDecimal("31364"), "오후 납품",
                at, "홍길동", at, null, null, null, null, null,
                List.of(new SalesOrderItemResponse(1, 15L, "DYE-001-01", "OO 염모제", "6N", "100ml", "BOTTLE", 10,
                                new BigDecimal("9000"), new BigDecimal("9000"), new BigDecimal("90000")),
                        new SalesOrderItemResponse(2, 22L, "SCI-001-01", "커트 가위", null, "6인치", "EA", 3,
                                new BigDecimal("89000"), new BigDecimal("85000"), new BigDecimal("255000"))));
    }

    private static UsernamePasswordAuthenticationToken as(UserRole role) {
        LoginUser user = new LoginUser(1L, "테스트", role, "sid", "jti", Instant.now().plusSeconds(600));
        return UsernamePasswordAuthenticationToken.authenticated(user, null, user.authorities());
    }
}
