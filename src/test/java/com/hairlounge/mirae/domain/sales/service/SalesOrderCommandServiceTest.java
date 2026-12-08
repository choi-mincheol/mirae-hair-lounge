package com.hairlounge.mirae.domain.sales.service;

import com.hairlounge.mirae.domain.customer.domain.CustomerStatus;
import com.hairlounge.mirae.domain.customer.dto.CustomerSaleInfo;
import com.hairlounge.mirae.domain.customer.service.CustomerQueryService;
import com.hairlounge.mirae.domain.product.domain.ProductUnit;
import com.hairlounge.mirae.domain.product.domain.SkuStatus;
import com.hairlounge.mirae.domain.product.mapper.SkuSaleInfo;
import com.hairlounge.mirae.domain.product.service.ProductQueryService;
import com.hairlounge.mirae.domain.sales.domain.DocSequenceType;
import com.hairlounge.mirae.domain.sales.domain.SalesOrderStatus;
import com.hairlounge.mirae.domain.sales.dto.SalesOrderCreateRequest;
import com.hairlounge.mirae.domain.sales.dto.SalesOrderItemRequest;
import com.hairlounge.mirae.domain.sales.dto.SalesOrderResponse;
import com.hairlounge.mirae.domain.sales.dto.SalesOrderUpdateRequest;
import com.hairlounge.mirae.domain.sales.mapper.DocSequenceMapper;
import com.hairlounge.mirae.domain.sales.mapper.SalesOrderInsertParam;
import com.hairlounge.mirae.domain.sales.mapper.SalesOrderItemValues;
import com.hairlounge.mirae.domain.sales.mapper.SalesOrderMapper;
import com.hairlounge.mirae.global.error.BusinessException;
import com.hairlounge.mirae.global.error.ErrorCode;
import com.hairlounge.mirae.global.error.FieldErrorDetail;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.willAnswer;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

/**
 * 판매 등록·수정·삭제 서비스 단위 테스트 (T06-01 — F-SAL-01, T06-02 — F-SAL-03, 시나리오: docs/menus/M05-sales.md 5장 1·2·3·7).
 *
 * <p>응답은 상세 조회({@code SalesOrderQueryService.detail})가 만들므로, 계산 결과는 <b>저장하는 값</b>(등록 파라미터·품목 목록)으로 확인한다.</p>
 *
 * <p>시계는 UTC 2026-12-07 15:30 = <b>한국 2026-12-08 00:30</b> 으로 고정한다 — "오늘" 이 한국 날짜로 계산되는지 함께 확인된다.</p>
 */
@ExtendWith(OutputCaptureExtension.class)
class SalesOrderCommandServiceTest {

    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-12-07T15:30:00Z"), ZoneOffset.UTC);
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 8);
    private static final long ACTOR = 7L;
    private static final long CUSTOMER = 3L;

    private final SalesOrderMapper orderMapper = mock(SalesOrderMapper.class);
    private final DocSequenceMapper sequenceMapper = mock(DocSequenceMapper.class);
    private final CustomerQueryService customerQueryService = mock(CustomerQueryService.class);
    private final ProductQueryService productQueryService = mock(ProductQueryService.class);
    private final SalesOrderQueryService queryService = mock(SalesOrderQueryService.class);
    private final SalesOrderCommandService service = new SalesOrderCommandService(
            orderMapper, sequenceMapper, customerQueryService, productQueryService, queryService, CLOCK);

    /** 상세 조회가 돌려줄 응답 (내용은 SalesOrderQueryServiceTest·통합 테스트에서 확인) */
    private final SalesOrderResponse detail = mock(SalesOrderResponse.class);

    /** 옵션 15: 염모제 6N 9,000원 / 22: 가위 89,000원 / 30: 판매중지 */
    private final SkuSaleInfo dye = new SkuSaleInfo(15L, "DYE-001-01", "OO 염모제", "6N", "100ml", ProductUnit.BOTTLE,
            new BigDecimal("9000"), SkuStatus.ON_SALE);
    private final SkuSaleInfo scissors = new SkuSaleInfo(22L, "SCI-001-01", "커트 가위", null, "6인치", ProductUnit.EA,
            new BigDecimal("89000"), SkuStatus.ON_SALE);
    private final SkuSaleInfo stopped = new SkuSaleInfo(30L, "OLD-001-01", "단종 리무버", null, null, ProductUnit.EA,
            new BigDecimal("5000"), SkuStatus.STOPPED);

    @BeforeEach
    void setUp() {
        given(customerQueryService.findForSale(CUSTOMER))
                .willReturn(Optional.of(new CustomerSaleInfo(CUSTOMER, "C-0003", "헤어살롱 봄", CustomerStatus.ACTIVE)));
        given(productQueryService.findSaleInfo(anyCollection())).willAnswer(inv -> {
            Collection<Long> ids = inv.getArgument(0);
            return Stream.of(dye, scissors, stopped).filter(s -> ids.contains(s.skuId()))
                    .collect(Collectors.toMap(SkuSaleInfo::skuId, Function.identity()));
        });
        given(sequenceMapper.next(eq(DocSequenceType.SALES_ORDER), any())).willReturn(3);
        // MyBatis 생성 키는 Mock 이 채우지 않는다 (S-031)
        willAnswer(inv -> {
            inv.<SalesOrderInsertParam>getArgument(0).setOrderId(101L);
            return 1;
        }).given(orderMapper).insert(any());
        given(queryService.detail(anyLong())).willReturn(detail);
        given(orderMapper.lockStatus(DRAFT_ID)).willReturn(Optional.of(SalesOrderStatus.DRAFT));
        given(orderMapper.lockStatus(CONFIRMED_ID)).willReturn(Optional.of(SalesOrderStatus.CONFIRMED));
        given(orderMapper.lockStatus(CANCELED_ID)).willReturn(Optional.of(SalesOrderStatus.CANCELED));
        given(orderMapper.lockStatus(MISSING_ID)).willReturn(Optional.empty());
    }

    private static final long DRAFT_ID = 201L;
    private static final long CONFIRMED_ID = 202L;
    private static final long CANCELED_ID = 203L;
    private static final long MISSING_ID = 299L;

    // ===== 정상 =====

    @Test
    @DisplayName("등록: 단가를 비우면 옵션 판매가, 직접 입력하면 그 값 — 금액·합계·공급가액·세액을 서버가 계산하고 판매번호는 판매일 기준 SO-yyyyMMdd-0003")
    void createsDraftWithServerCalculatedAmounts() {
        SalesOrderResponse res = service.create(ACTOR, request(TODAY, "  오후 납품 ",
                line(15L, 10, null), line(22L, 3, "85000")));

        // 9,000 × 10 + 85,000 × 3 = 345,000 → 공급가액 round(345,000 / 1.1) = 313,636, 세액 31,364
        assertThat(savedItems())
                .extracting(SalesOrderItemValues::lineNo, SalesOrderItemValues::skuId, SalesOrderItemValues::skuCode,
                        SalesOrderItemValues::productName, SalesOrderItemValues::optionName, SalesOrderItemValues::spec,
                        SalesOrderItemValues::unit, SalesOrderItemValues::quantity,
                        i -> i.basePrice().toPlainString(), i -> i.unitPrice().toPlainString(), i -> i.amount().toPlainString())
                .containsExactly(
                        tuple(1, 15L, "DYE-001-01", "OO 염모제", "6N", "100ml", "BOTTLE", 10, "9000", "9000", "90000"),
                        tuple(2, 22L, "SCI-001-01", "커트 가위", null, "6인치", "EA", 3, "89000", "85000", "255000"));
        // 응답은 저장한 판매(101)의 상세 조회 결과
        assertThat(res).isSameAs(detail);
        verify(queryService).detail(101L);

        // 저장 값도 같은 계산 결과, 판매 → 품목 순서로 등록
        ArgumentCaptor<SalesOrderInsertParam> param = ArgumentCaptor.forClass(SalesOrderInsertParam.class);
        InOrder order = inOrder(sequenceMapper, orderMapper);
        order.verify(sequenceMapper).next(DocSequenceType.SALES_ORDER, TODAY);
        order.verify(orderMapper).insert(param.capture());
        order.verify(orderMapper).insertItems(eq(101L), anyList());
        assertThat(param.getValue().getOrderNo()).isEqualTo("SO-20261208-0003");
        assertThat(param.getValue().getCustomerId()).isEqualTo(CUSTOMER);
        assertThat(param.getValue().getOrderDate()).isEqualTo(TODAY);
        assertThat(param.getValue().getMemo()).isEqualTo("오후 납품");
        assertThat(param.getValue().getTotalAmount()).isEqualByComparingTo("345000");
        assertThat(param.getValue().getSupplyAmount()).isEqualByComparingTo("313636");
        assertThat(param.getValue().getVatAmount()).isEqualByComparingTo("31364");
        assertThat(param.getValue().getCreatedBy()).isEqualTo(ACTOR);
        assertThat(param.getValue().getCreatedAt()).isEqualTo(OffsetDateTime.now(CLOCK));
    }

    @Test
    @DisplayName("빈 메모는 저장하지 않는다(null)")
    void blankMemoStoredAsNull() {
        service.create(ACTOR, request(TODAY, "   ", line(15L, 1, null)));

        assertThat(savedOrder().getMemo()).isNull();
    }

    @Test
    @DisplayName("같은 옵션이 같은 단가로 여러 줄이면 처음 나온 자리에 수량을 합쳐 한 줄로 — 행 번호는 1부터 다시 매긴다")
    void mergesSameSkuLines() {
        service.create(ACTOR, request(TODAY, null, line(15L, 2, null), line(22L, 1, null), line(15L, 5, "9000")));

        assertThat(savedItems())
                .extracting(SalesOrderItemValues::lineNo, SalesOrderItemValues::skuId, SalesOrderItemValues::quantity,
                        i -> i.amount().toPlainString())
                .containsExactly(tuple(1, 15L, 7, "63000"), tuple(2, 22L, 1, "89000"));
        assertThat(savedOrder().getTotalAmount()).isEqualByComparingTo("152000");
    }

    @Test
    @DisplayName("단가를 기준가와 다르게 입력한 줄만 기록(애플리케이션 로그)을 남긴다 — 누가·어느 판매·옵션·기준가→단가")
    void logsManualPriceChange(CapturedOutput output) {
        service.create(ACTOR, request(TODAY, null, line(15L, 1, null), line(22L, 1, "85000")));

        assertThat(output).contains("판매 단가 직접 변경: orderId=101, orderNo=SO-20261208-0003, skuId=22, basePrice=89000, unitPrice=85000, by=7")
                .doesNotContain("skuId=15, basePrice");
    }

    // ===== 판매일 =====

    @ParameterizedTest(name = "{0} → 허용 {1}")
    @CsvSource({"2025-12-08, true", "2025-12-07, false", "2027-01-07, true", "2027-01-08, false", "2026-12-08, true"})
    @DisplayName("판매일은 오늘(한국 날짜 2026-12-08) 기준 1년 전 ~ 30일 후만 — 벗어나면 400 orderDate, 아무것도 저장하지 않음")
    void orderDateRange(LocalDate orderDate, boolean allowed) {
        if (allowed) {
            service.create(ACTOR, request(orderDate, null, line(15L, 1, null)));
            assertThat(savedOrder().getOrderDate()).isEqualTo(orderDate);
            verify(sequenceMapper).next(DocSequenceType.SALES_ORDER, orderDate);
            return;
        }
        assertThatThrownBy(() -> service.create(ACTOR, request(orderDate, null, line(15L, 1, null))))
                .isInstanceOfSatisfying(BusinessException.class, e -> {
                    assertThat(e.getErrorCode()).isEqualTo(ErrorCode.INVALID_INPUT);
                    assertThat(e.getErrors()).extracting(FieldErrorDetail::field).containsExactly("orderDate");
                });
        verify(sequenceMapper, never()).next(any(), any());
        verify(orderMapper, never()).insert(any());
    }

    // ===== 거래처 · 옵션 =====

    @Test
    @DisplayName("없거나 삭제된 거래처 → 404 CUSTOMER_NOT_FOUND, 비활성 거래처 → 409 CUSTOMER_INACTIVE (저장 안 함)")
    void customerMustBeActive() {
        given(customerQueryService.findForSale(99L)).willReturn(Optional.empty());
        given(customerQueryService.findForSale(4L))
                .willReturn(Optional.of(new CustomerSaleInfo(4L, "C-0004", "휴업 미용실", CustomerStatus.INACTIVE)));

        assertThatThrownBy(() -> service.create(ACTOR, new SalesOrderCreateRequest(99L, TODAY, null, List.of(line(15L, 1, null)))))
                .isInstanceOfSatisfying(BusinessException.class, e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.CUSTOMER_NOT_FOUND));
        assertThatThrownBy(() -> service.create(ACTOR, new SalesOrderCreateRequest(4L, TODAY, null, List.of(line(15L, 1, null)))))
                .isInstanceOfSatisfying(BusinessException.class, e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.CUSTOMER_INACTIVE));
        verify(orderMapper, never()).insert(any());
    }

    @Test
    @DisplayName("없거나 삭제된 옵션 → 404 PRODUCT_SKU_NOT_FOUND, 문제 줄을 모두 items[n].skuId 로 — 판매중지 줄이 함께 있어도 404 가 먼저")
    void missingSkusReportedFirst() {
        assertThatThrownBy(() -> service.create(ACTOR, request(TODAY, null,
                line(15L, 1, null), line(77L, 1, null), line(30L, 1, null), line(88L, 1, null))))
                .isInstanceOfSatisfying(BusinessException.class, e -> {
                    assertThat(e.getErrorCode()).isEqualTo(ErrorCode.PRODUCT_SKU_NOT_FOUND);
                    assertThat(e.getErrors()).extracting(FieldErrorDetail::field).containsExactly("items[1].skuId", "items[3].skuId");
                });
        verify(orderMapper, never()).insert(any());
    }

    @Test
    @DisplayName("판매중지 옵션 → 409 PRODUCT_SKU_STOPPED, 문제 줄과 옵션 코드를 알려 준다 (저장 안 함)")
    void stoppedSkuRejected() {
        assertThatThrownBy(() -> service.create(ACTOR, request(TODAY, null, line(15L, 1, null), line(30L, 2, null))))
                .isInstanceOfSatisfying(BusinessException.class, e -> {
                    assertThat(e.getErrorCode()).isEqualTo(ErrorCode.PRODUCT_SKU_STOPPED);
                    assertThat(e.getErrors()).extracting(FieldErrorDetail::field, FieldErrorDetail::reason)
                            .containsExactly(tuple("items[1].skuId", "판매중지된 옵션입니다. (OLD-001-01)"));
                });
        verify(sequenceMapper, never()).next(any(), any());
        verify(orderMapper, never()).insert(any());
    }

    // ===== 같은 옵션 · 한도 =====

    @Test
    @DisplayName("같은 옵션인데 단가가 다르면(비운 줄은 판매가로 비교) 400 — 몇 번 줄과 다른지 알려 준다")
    void sameSkuDifferentPriceRejected() {
        assertThatThrownBy(() -> service.create(ACTOR, request(TODAY, null, line(15L, 1, null), line(22L, 1, null), line(15L, 1, "8000"))))
                .isInstanceOfSatisfying(BusinessException.class, e -> {
                    assertThat(e.getErrorCode()).isEqualTo(ErrorCode.INVALID_INPUT);
                    assertThat(e.getErrors()).extracting(FieldErrorDetail::field, FieldErrorDetail::reason)
                            .containsExactly(tuple("items[2].unitPrice", "같은 옵션이 1번 줄과 단가가 다릅니다. 한 줄로 입력해 주세요."));
                });
        verify(orderMapper, never()).insert(any());
    }

    @Test
    @DisplayName("같은 옵션을 합친 수량이 99,999 를 넘으면 400 items[n].quantity")
    void mergedQuantityLimit() {
        assertThatThrownBy(() -> service.create(ACTOR, request(TODAY, null, line(15L, 60000, null), line(15L, 40000, null))))
                .isInstanceOfSatisfying(BusinessException.class, e -> {
                    assertThat(e.getErrorCode()).isEqualTo(ErrorCode.INVALID_INPUT);
                    assertThat(e.getErrors()).extracting(FieldErrorDetail::field).containsExactly("items[1].quantity");
                });
    }

    @Test
    @DisplayName("합계가 DB 한도(999,999,999,999원)를 넘으면 400 items — 번호를 발급하지 않는다")
    void totalAmountLimit() {
        // 1억 원 × 99,999개 = 9,999,900,000,000원
        assertThatThrownBy(() -> service.create(ACTOR, request(TODAY, null, line(15L, 99999, "100000000"))))
                .isInstanceOfSatisfying(BusinessException.class, e -> {
                    assertThat(e.getErrorCode()).isEqualTo(ErrorCode.INVALID_INPUT);
                    assertThat(e.getErrors()).extracting(FieldErrorDetail::field).containsExactly("items");
                });
        verify(sequenceMapper, never()).next(any(), any());
    }

    // ===== 수정 (T06-02) =====

    @Test
    @DisplayName("수정: 판매 행을 먼저 잠그고 → 머리 정보 수정 → 품목 전체 교체 (금액 서버 재계산, 판매번호는 발급하지 않음)")
    void updatesDraftAndReplacesItems() {
        SalesOrderResponse res = service.update(ACTOR, DRAFT_ID, updateRequest(TODAY.minusDays(3), " 수정 메모 ",
                line(22L, 2, null), line(15L, 1, "8500")));

        // 89,000 × 2 + 8,500 = 186,500 → 공급가액 169,545, 세액 16,955
        InOrder order = inOrder(orderMapper);
        order.verify(orderMapper).lockStatus(DRAFT_ID);
        order.verify(orderMapper).updateHeader(eq(DRAFT_ID), eq(CUSTOMER), eq(TODAY.minusDays(3)),
                eq(new BigDecimal("186500")), eq(new BigDecimal("169545")), eq(new BigDecimal("16955")),
                eq("수정 메모"), eq(OffsetDateTime.now(CLOCK)), eq(ACTOR));
        order.verify(orderMapper).deleteItems(DRAFT_ID);
        order.verify(orderMapper).insertItems(eq(DRAFT_ID), anyList());
        assertThat(savedItems(DRAFT_ID))
                .extracting(SalesOrderItemValues::lineNo, SalesOrderItemValues::skuId, SalesOrderItemValues::quantity,
                        i -> i.unitPrice().toPlainString(), i -> i.amount().toPlainString())
                .containsExactly(tuple(1, 22L, 2, "89000", "178000"), tuple(2, 15L, 1, "8500", "8500"));
        assertThat(res).isSameAs(detail);
        verify(queryService).detail(DRAFT_ID);
        verifyNoInteractions(sequenceMapper);
        verify(orderMapper, never()).insert(any());
    }

    @Test
    @DisplayName("수정에서도 단가 직접 변경을 기록한다")
    void updateLogsManualPriceChange(CapturedOutput output) {
        service.update(ACTOR, DRAFT_ID, updateRequest(TODAY, null, line(15L, 1, "8500")));

        assertThat(output).contains("판매 단가 직접 변경: orderId=201, orderNo=null, skuId=15, basePrice=9000, unitPrice=8500, by=7");
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource({"202", "203"})
    @DisplayName("확정·취소된 판매는 수정 불가 → 409 INVALID_ORDER_STATUS (아무것도 바꾸지 않음) — 시나리오 7")
    void updateRejectsNonDraft(long orderId) {
        assertThatThrownBy(() -> service.update(ACTOR, orderId, updateRequest(TODAY, null, line(15L, 1, null))))
                .isInstanceOfSatisfying(BusinessException.class, e -> {
                    assertThat(e.getErrorCode()).isEqualTo(ErrorCode.INVALID_ORDER_STATUS);
                    assertThat(e.getMessage()).isEqualTo("확정·취소된 판매는 수정할 수 없습니다.");
                });
        verify(orderMapper, never()).updateHeader(anyLong(), anyLong(), any(), any(), any(), any(), any(), any(), anyLong());
        verify(orderMapper, never()).deleteItems(anyLong());
        verify(orderMapper, never()).insertItems(anyLong(), anyList());
    }

    @Test
    @DisplayName("없는 판매 수정 → 404 SALES_ORDER_NOT_FOUND — 입력 오류(판매일 범위)보다 먼저 알린다")
    void updateMissingOrderBeforeInputErrors() {
        assertThatThrownBy(() -> service.update(ACTOR, MISSING_ID, updateRequest(TODAY.minusYears(5), null, line(15L, 1, null))))
                .isInstanceOfSatisfying(BusinessException.class, e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.SALES_ORDER_NOT_FOUND));
        verify(orderMapper, never()).deleteItems(anyLong());
    }

    @Test
    @DisplayName("수정도 등록과 같은 규칙 — 비활성 거래처 409, 판매중지 옵션 409 (품목을 지우지 않음)")
    void updateAppliesCreateRules() {
        given(customerQueryService.findForSale(4L))
                .willReturn(Optional.of(new CustomerSaleInfo(4L, "C-0004", "휴업 미용실", CustomerStatus.INACTIVE)));

        assertThatThrownBy(() -> service.update(ACTOR, DRAFT_ID,
                new SalesOrderUpdateRequest(4L, TODAY, null, List.of(line(15L, 1, null)))))
                .isInstanceOfSatisfying(BusinessException.class, e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.CUSTOMER_INACTIVE));
        assertThatThrownBy(() -> service.update(ACTOR, DRAFT_ID, updateRequest(TODAY, null, line(30L, 1, null))))
                .isInstanceOfSatisfying(BusinessException.class, e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.PRODUCT_SKU_STOPPED));
        verify(orderMapper, never()).deleteItems(anyLong());
    }

    // ===== 삭제 (T06-02) =====

    @Test
    @DisplayName("삭제: 잠금 → 임시 저장 삭제 (품목은 CASCADE)")
    void deletesDraft(CapturedOutput output) {
        service.delete(ACTOR, DRAFT_ID);

        InOrder order = inOrder(orderMapper);
        order.verify(orderMapper).lockStatus(DRAFT_ID);
        order.verify(orderMapper).deleteDraft(DRAFT_ID);
        assertThat(output).contains("판매 삭제(임시 저장): orderId=201, by=7");
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource({"202", "203"})
    @DisplayName("확정·취소된 판매는 삭제 불가 → 409 INVALID_ORDER_STATUS — 확정 건은 취소를 안내 (시나리오 7)")
    void deleteRejectsNonDraft(long orderId) {
        assertThatThrownBy(() -> service.delete(ACTOR, orderId))
                .isInstanceOfSatisfying(BusinessException.class, e -> {
                    assertThat(e.getErrorCode()).isEqualTo(ErrorCode.INVALID_ORDER_STATUS);
                    assertThat(e.getMessage()).isEqualTo("확정·취소된 판매는 삭제할 수 없습니다. 확정 건은 취소해 주세요.");
                });
        verify(orderMapper, never()).deleteDraft(anyLong());
    }

    @Test
    @DisplayName("없는 판매 삭제 → 404 SALES_ORDER_NOT_FOUND")
    void deleteMissingOrder() {
        assertThatThrownBy(() -> service.delete(ACTOR, MISSING_ID))
                .isInstanceOfSatisfying(BusinessException.class, e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.SALES_ORDER_NOT_FOUND));
        verify(orderMapper, never()).deleteDraft(anyLong());
    }

    // ===== 부가세 =====

    @ParameterizedTest(name = "합계 {0} → 공급가액 {1}")
    @CsvSource({"0, 0", "1, 1", "5, 5", "15, 14", "100, 91", "11000, 10000", "345000, 313636", "999999999999, 909090909090"})
    @DisplayName("공급가액 = round(합계 / 1.1) 반올림, 세액 = 합계 − 공급가액 (부가세 포함 단가, 요구사항 Q1)")
    void supplyAmountRounding(String total, String expectedSupply) {
        assertThat(SalesOrderCommandService.supplyAmount(new BigDecimal(total))).isEqualByComparingTo(expectedSupply);
    }

    // ===== 도우미 =====

    /** 등록에 넘긴 판매 머리 값 */
    private SalesOrderInsertParam savedOrder() {
        ArgumentCaptor<SalesOrderInsertParam> param = ArgumentCaptor.forClass(SalesOrderInsertParam.class);
        verify(orderMapper).insert(param.capture());
        return param.getValue();
    }

    /** 등록(판매 101)에 넘긴 품목 */
    private List<SalesOrderItemValues> savedItems() {
        return savedItems(101L);
    }

    @SuppressWarnings("unchecked")
    private List<SalesOrderItemValues> savedItems(long orderId) {
        ArgumentCaptor<List<SalesOrderItemValues>> items = ArgumentCaptor.forClass(List.class);
        verify(orderMapper).insertItems(eq(orderId), items.capture());
        return items.getValue();
    }

    private static SalesOrderUpdateRequest updateRequest(LocalDate orderDate, String memo, SalesOrderItemRequest... items) {
        return new SalesOrderUpdateRequest(CUSTOMER, orderDate, memo, List.of(items));
    }

    private static SalesOrderCreateRequest request(LocalDate orderDate, String memo, SalesOrderItemRequest... items) {
        return new SalesOrderCreateRequest(CUSTOMER, orderDate, memo, List.of(items));
    }

    private static SalesOrderItemRequest line(long skuId, int quantity, String unitPrice) {
        return new SalesOrderItemRequest(skuId, quantity, unitPrice == null ? null : new BigDecimal(unitPrice));
    }
}
