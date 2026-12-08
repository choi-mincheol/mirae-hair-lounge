package com.hairlounge.mirae.domain.sales.service;

import java.util.Map;
import com.hairlounge.mirae.global.audit.AuditTargetType;
import com.hairlounge.mirae.global.audit.AuditChanges;
import com.hairlounge.mirae.global.audit.AuditAction;
import com.hairlounge.mirae.global.audit.AuditLogger;
import com.hairlounge.mirae.domain.customer.domain.CustomerStatus;
import com.hairlounge.mirae.domain.customer.dto.CustomerSaleInfo;
import com.hairlounge.mirae.domain.customer.service.CustomerQueryService;
import com.hairlounge.mirae.domain.inventory.dto.StockChangeLine;
import com.hairlounge.mirae.domain.inventory.service.InventoryCommandService;
import com.hairlounge.mirae.domain.product.domain.ProductUnit;
import com.hairlounge.mirae.domain.product.domain.SkuStatus;
import com.hairlounge.mirae.domain.product.mapper.SkuSaleInfo;
import com.hairlounge.mirae.domain.product.service.ProductQueryService;
import com.hairlounge.mirae.domain.sales.domain.DocSequenceType;
import com.hairlounge.mirae.domain.sales.domain.SalesOrderStatus;
import com.hairlounge.mirae.domain.sales.dto.SalesOrderCreateRequest;
import com.hairlounge.mirae.domain.sales.dto.SalesOrderItemRequest;
import com.hairlounge.mirae.domain.sales.dto.SalesOrderItemResponse;
import com.hairlounge.mirae.domain.sales.dto.SalesOrderResponse;
import com.hairlounge.mirae.domain.sales.dto.SalesOrderStatusRequest;
import com.hairlounge.mirae.domain.sales.dto.SalesOrderUpdateRequest;
import com.hairlounge.mirae.domain.sales.mapper.DocSequenceMapper;
import com.hairlounge.mirae.domain.sales.mapper.SalesOrderInsertParam;
import com.hairlounge.mirae.domain.sales.mapper.SalesOrderItemValues;
import com.hairlounge.mirae.domain.sales.mapper.SalesOrderLockRow;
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
import static org.mockito.BDDMockito.willThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

/**
 * 판매 등록·수정·삭제·확정·취소 서비스 단위 테스트 (T06-01 — F-SAL-01, T06-02 — F-SAL-03, T06-03 — F-SAL-04·05,
 * 시나리오: docs/menus/M05-sales.md 5장 1·2·3·5·7·9 — 재고 계산 자체는 InventoryCommandServiceTest·통합 테스트).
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
    private final InventoryCommandService inventoryCommandService = mock(InventoryCommandService.class);
    private final AuditLogger auditLogger = mock(AuditLogger.class);
    private final SalesOrderCommandService service = new SalesOrderCommandService(
            orderMapper, sequenceMapper, customerQueryService, productQueryService, queryService, inventoryCommandService,
            auditLogger, CLOCK);

    @SuppressWarnings("unchecked")
    private final ArgumentCaptor<List<StockChangeLine>> stockLines = ArgumentCaptor.forClass(List.class);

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
        given(orderMapper.lockById(DRAFT_ID)).willReturn(Optional.of(locked(DRAFT_ID, SalesOrderStatus.DRAFT, ACTOR)));
        given(orderMapper.lockById(CONFIRMED_ID)).willReturn(Optional.of(locked(CONFIRMED_ID, SalesOrderStatus.CONFIRMED, ACTOR)));
        given(orderMapper.lockById(CANCELED_ID)).willReturn(Optional.of(locked(CANCELED_ID, SalesOrderStatus.CANCELED, ACTOR)));
        given(orderMapper.lockById(MISSING_ID)).willReturn(Optional.empty());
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
        order.verify(orderMapper).lockById(DRAFT_ID);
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
        // T08-01: 감사 로그의 변경 전 값(수정 전)과 응답(수정 후)으로 정확히 두 번 읽는다
        verify(queryService, times(2)).detail(DRAFT_ID);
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
        order.verify(orderMapper).lockById(DRAFT_ID);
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

    // ===== 확정 · 취소 (T06-03) =====

    @Test
    @DisplayName("확정: 판매 행 잠금 → 거래처·옵션 재검사 → 재고 차감(품목 줄 위치·스냅샷 이름) → 확정 저장, 응답은 상세")
    void confirmDecreasesStock() {
        given(orderMapper.findItems(DRAFT_ID)).willReturn(List.of(item(1, 15L, "6N", 10), item(2, 22L, null, 3)));

        SalesOrderResponse res = service.changeStatus(ACTOR, false, DRAFT_ID, new SalesOrderStatusRequest(SalesOrderStatus.CONFIRMED, null));

        InOrder order = inOrder(orderMapper, customerQueryService, productQueryService, inventoryCommandService);
        order.verify(orderMapper).lockById(DRAFT_ID);
        order.verify(customerQueryService).findForSale(CUSTOMER);
        order.verify(productQueryService).findSaleInfo(List.of(15L, 22L));
        order.verify(inventoryCommandService).saleOut(eq(DRAFT_ID), eq("SO-" + DRAFT_ID), stockLines.capture(), eq(ACTOR));
        order.verify(orderMapper).confirm(DRAFT_ID, OffsetDateTime.now(CLOCK), ACTOR);
        assertThat(stockLines.getValue())
                .extracting(StockChangeLine::skuId, StockChangeLine::quantity, StockChangeLine::errorField, StockChangeLine::label)
                .containsExactly(tuple(15L, 10, "items[0].quantity", "스냅 상품 6N"), tuple(22L, 3, "items[1].quantity", "스냅 상품"));
        assertThat(res).isSameAs(detail);
        verify(queryService).detail(DRAFT_ID);
    }

    @ParameterizedTest(name = "{0} → {1}")
    @CsvSource({"202, 이미 확정된 판매입니다.", "203, 취소된 판매는 확정할 수 없습니다."})
    @DisplayName("확정은 임시 저장만 — 확정·취소 건은 409 INVALID_ORDER_STATUS, 재고를 건드리지 않음")
    void confirmOnlyDraft(long orderId, String message) {
        assertThatThrownBy(() -> service.changeStatus(ACTOR, true, orderId, new SalesOrderStatusRequest(SalesOrderStatus.CONFIRMED, null)))
                .isInstanceOfSatisfying(BusinessException.class, e -> {
                    assertThat(e.getErrorCode()).isEqualTo(ErrorCode.INVALID_ORDER_STATUS);
                    assertThat(e.getMessage()).isEqualTo(message);
                });
        verifyNoInteractions(inventoryCommandService);
        verify(orderMapper, never()).confirm(anyLong(), any(), anyLong());
    }

    @Test
    @DisplayName("확정 시 거래처가 비활성이면 409 CUSTOMER_INACTIVE (재고 그대로)")
    void confirmRejectsInactiveCustomer() {
        given(customerQueryService.findForSale(CUSTOMER))
                .willReturn(Optional.of(new CustomerSaleInfo(CUSTOMER, "C-0003", "헤어살롱 봄", CustomerStatus.INACTIVE)));

        assertThatThrownBy(() -> service.changeStatus(ACTOR, false, DRAFT_ID, new SalesOrderStatusRequest(SalesOrderStatus.CONFIRMED, null)))
                .isInstanceOfSatisfying(BusinessException.class, e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.CUSTOMER_INACTIVE));
        verifyNoInteractions(inventoryCommandService);
    }

    @Test
    @DisplayName("확정 시 그사이 판매중지·삭제된 옵션 → 409 PRODUCT_SKU_STOPPED, 줄마다 사유와 옵션 코드 (재고 그대로)")
    void confirmRejectsStoppedOrDeletedSkus() {
        given(orderMapper.findItems(DRAFT_ID)).willReturn(List.of(item(1, 15L, "6N", 1), item(2, 30L, null, 1), item(3, 77L, null, 1)));

        assertThatThrownBy(() -> service.changeStatus(ACTOR, false, DRAFT_ID, new SalesOrderStatusRequest(SalesOrderStatus.CONFIRMED, null)))
                .isInstanceOfSatisfying(BusinessException.class, e -> {
                    assertThat(e.getErrorCode()).isEqualTo(ErrorCode.PRODUCT_SKU_STOPPED);
                    assertThat(e.getErrors()).extracting(FieldErrorDetail::field, FieldErrorDetail::reason).containsExactly(
                            tuple("items[1].skuId", "판매중지된 옵션입니다. (SKU-30)"),
                            tuple("items[2].skuId", "삭제된 옵션입니다. (SKU-77)"));
                });
        verifyNoInteractions(inventoryCommandService);
    }

    @Test
    @DisplayName("확정 시 재고 부족(재고 서비스의 409)이면 확정 저장을 하지 않는다")
    void confirmStopsOnShortage() {
        given(orderMapper.findItems(DRAFT_ID)).willReturn(List.of(item(1, 15L, "6N", 10)));
        willThrow(new BusinessException(ErrorCode.INSUFFICIENT_STOCK)).given(inventoryCommandService)
                .saleOut(anyLong(), any(), anyList(), anyLong());

        assertThatThrownBy(() -> service.changeStatus(ACTOR, false, DRAFT_ID, new SalesOrderStatusRequest(SalesOrderStatus.CONFIRMED, null)))
                .isInstanceOfSatisfying(BusinessException.class, e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.INSUFFICIENT_STOCK));
        verify(orderMapper, never()).confirm(anyLong(), any(), anyLong());
    }

    @Test
    @DisplayName("취소: 등록자 본인(일반 사용자) → 재고 복원 → 취소 저장(사유 앞뒤 공백 제거)")
    void cancelRestoresStock(CapturedOutput output) {
        given(orderMapper.findItems(CONFIRMED_ID)).willReturn(List.of(item(1, 15L, "6N", 10)));

        SalesOrderResponse res = service.changeStatus(ACTOR, false, CONFIRMED_ID,
                new SalesOrderStatusRequest(SalesOrderStatus.CANCELED, "  거래처 주문 취소 "));

        InOrder order = inOrder(orderMapper, inventoryCommandService);
        order.verify(orderMapper).lockById(CONFIRMED_ID);
        order.verify(inventoryCommandService).saleCancelIn(eq(CONFIRMED_ID), eq("SO-" + CONFIRMED_ID), stockLines.capture(), eq(ACTOR));
        order.verify(orderMapper).cancel(CONFIRMED_ID, "거래처 주문 취소", OffsetDateTime.now(CLOCK), ACTOR);
        assertThat(stockLines.getValue()).extracting(StockChangeLine::skuId, StockChangeLine::quantity).containsExactly(tuple(15L, 10));
        assertThat(res).isSameAs(detail);
        assertThat(output).contains("판매 취소: orderId=202, orderNo=SO-202, items=1, reason=거래처 주문 취소, by=7");
        verifyNoInteractions(customerQueryService);
    }

    @Test
    @DisplayName("취소 권한: 일반 사용자가 남의 판매 → 403 ACCESS_DENIED(상태보다 먼저), 관리자는 남의 판매도 취소")
    void cancelPermission() {
        given(orderMapper.lockById(204L)).willReturn(Optional.of(locked(204L, SalesOrderStatus.CONFIRMED, 99L)));
        given(orderMapper.lockById(205L)).willReturn(Optional.of(locked(205L, SalesOrderStatus.DRAFT, 99L)));
        given(orderMapper.findItems(204L)).willReturn(List.of(item(1, 15L, "6N", 1)));
        SalesOrderStatusRequest cancel = new SalesOrderStatusRequest(SalesOrderStatus.CANCELED, "사유");

        assertThatThrownBy(() -> service.changeStatus(ACTOR, false, 204L, cancel))
                .isInstanceOfSatisfying(BusinessException.class, e -> {
                    assertThat(e.getErrorCode()).isEqualTo(ErrorCode.ACCESS_DENIED);
                    assertThat(e.getMessage()).isEqualTo("본인이 등록한 판매만 취소할 수 있습니다. 관리자에게 요청해 주세요.");
                });
        assertThatThrownBy(() -> service.changeStatus(ACTOR, false, 205L, cancel))
                .isInstanceOfSatisfying(BusinessException.class, e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.ACCESS_DENIED));
        verifyNoInteractions(inventoryCommandService);

        service.changeStatus(ACTOR, true, 204L, cancel);
        verify(orderMapper).cancel(204L, "사유", OffsetDateTime.now(CLOCK), ACTOR);
    }

    @ParameterizedTest(name = "{0} → {1}")
    @CsvSource({"201, 임시 저장 판매는 취소하지 않고 삭제합니다.", "203, 이미 취소된 판매입니다."})
    @DisplayName("취소는 확정 건만 — 임시 저장·취소 건(재취소, 시나리오 9)은 409, 재고 그대로")
    void cancelOnlyConfirmed(long orderId, String message) {
        assertThatThrownBy(() -> service.changeStatus(ACTOR, false, orderId, new SalesOrderStatusRequest(SalesOrderStatus.CANCELED, "사유")))
                .isInstanceOfSatisfying(BusinessException.class, e -> {
                    assertThat(e.getErrorCode()).isEqualTo(ErrorCode.INVALID_ORDER_STATUS);
                    assertThat(e.getMessage()).isEqualTo(message);
                });
        verifyNoInteractions(inventoryCommandService);
        verify(orderMapper, never()).cancel(anyLong(), any(), any(), anyLong());
    }

    @Test
    @DisplayName("상태·사유 조합 400 (잠그기 전): DRAFT 로 변경, 취소 사유 없음·공백, 확정에 사유")
    void statusRequestCombination() {
        Object[][] cases = {
                {new SalesOrderStatusRequest(SalesOrderStatus.DRAFT, null), "status"},
                {new SalesOrderStatusRequest(SalesOrderStatus.CANCELED, null), "cancelReason"},
                {new SalesOrderStatusRequest(SalesOrderStatus.CANCELED, "   "), "cancelReason"},
                {new SalesOrderStatusRequest(SalesOrderStatus.CONFIRMED, "사유"), "cancelReason"},
        };
        for (Object[] c : cases) {
            assertThatThrownBy(() -> service.changeStatus(ACTOR, true, CONFIRMED_ID, (SalesOrderStatusRequest) c[0]))
                    .isInstanceOfSatisfying(BusinessException.class, e -> {
                        assertThat(e.getErrorCode()).isEqualTo(ErrorCode.INVALID_INPUT);
                        assertThat(e.getErrors()).extracting(FieldErrorDetail::field).containsExactly((String) c[1]);
                    });
        }
        verify(orderMapper, never()).lockById(anyLong());
    }

    @Test
    @DisplayName("없는 판매 확정·취소 → 404 SALES_ORDER_NOT_FOUND")
    void changeStatusMissingOrder() {
        assertThatThrownBy(() -> service.changeStatus(ACTOR, true, MISSING_ID, new SalesOrderStatusRequest(SalesOrderStatus.CONFIRMED, null)))
                .isInstanceOfSatisfying(BusinessException.class, e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.SALES_ORDER_NOT_FOUND));
        verifyNoInteractions(inventoryCommandService);
    }

    // ===== 부가세 =====

    @ParameterizedTest(name = "합계 {0} → 공급가액 {1}")
    @CsvSource({"0, 0", "1, 1", "5, 5", "15, 14", "100, 91", "11000, 10000", "345000, 313636", "999999999999, 909090909090"})
    @DisplayName("공급가액 = round(합계 / 1.1) 반올림, 세액 = 합계 − 공급가액 (부가세 포함 단가, 요구사항 Q1)")
    void supplyAmountRounding(String total, String expectedSupply) {
        assertThat(SalesOrderCommandService.supplyAmount(new BigDecimal(total))).isEqualByComparingTo(expectedSupply);
    }

    // ===== 도우미 =====

    // ===== 감사 로그 (T08-01) =====

    @Test
    @DisplayName("감사 로그 등록: CREATE · 판매번호·거래처, 판매일·합계·품목 수, 단가 직접 변경 줄(priceOverrides: 옵션 코드·기준가·입력 단가)")
    void auditCreate() {
        given(queryService.detail(101L)).willReturn(response(101L, "SO-20261208-0003", SalesOrderStatus.DRAFT, "C-0003",
                TODAY, "17500", null, List.of(item(1, 15L, "6N", 1))));

        service.create(ACTOR, request(TODAY, null, line(15L, 1, "8500"), line(22L, 1, null)));

        ArgumentCaptor<AuditChanges> detailCaptor = ArgumentCaptor.forClass(AuditChanges.class);
        verify(auditLogger).record(eq(ACTOR), eq(AuditAction.CREATE), eq(AuditTargetType.SALES_ORDER), eq(101L), detailCaptor.capture());
        Map<String, Object> map = detailCaptor.getValue().toMap();
        assertThat(map).containsEntry("target", Map.of("orderNo", "SO-20261208-0003", "customerCode", "C-0003", "salonName", "헤어살롱 봄"))
                .containsEntry("orderDate", TODAY).containsEntry("itemCount", 1);
        assertThat(map.get("priceOverrides")).isEqualTo(List.of(
                Map.of("skuCode", "DYE-001-01", "basePrice", new BigDecimal("9000"), "unitPrice", new BigDecimal("8500"))));
    }

    @Test
    @DisplayName("감사 로그 수정: UPDATE · 바뀐 항목만 전→후(합계·품목), 메모는 값 없이 '바뀌었음' 만, 그대로인 거래처·판매일은 없음 / 바뀐 것이 없으면 기록 안 함")
    void auditUpdate() {
        SalesOrderResponse before = response(DRAFT_ID, "SO-201", SalesOrderStatus.DRAFT, "C-0003", TODAY, "1000", "010-1234-5678 로 연락",
                List.of(item(1, 15L, "6N", 1)));
        SalesOrderResponse after = response(DRAFT_ID, "SO-201", SalesOrderStatus.DRAFT, "C-0003", TODAY, "3000", "오후 납품",
                List.of(item(1, 15L, "6N", 3)));
        given(queryService.detail(DRAFT_ID)).willReturn(before, after);

        service.update(ACTOR, DRAFT_ID, updateRequest(TODAY, "오후 납품", line(15L, 3, null)));

        ArgumentCaptor<AuditChanges> detailCaptor = ArgumentCaptor.forClass(AuditChanges.class);
        verify(auditLogger).record(eq(ACTOR), eq(AuditAction.UPDATE), eq(AuditTargetType.SALES_ORDER), eq(DRAFT_ID), detailCaptor.capture());
        @SuppressWarnings("unchecked")
        Map<String, Object> changes = (Map<String, Object>) detailCaptor.getValue().toMap().get("changes");
        assertThat(changes).containsOnlyKeys("totalAmount", "items", "memo");
        assertThat(changes.get("items")).isEqualTo(Map.of("before", List.of("SKU-15 1×1000"), "after", List.of("SKU-15 3×1000")));
        assertThat(changes.get("memo")).isEqualTo(Map.of("changed", true));
        assertThat(detailCaptor.getValue().toMap().toString()).doesNotContain("010-1234-5678").doesNotContain("오후 납품");

        org.mockito.Mockito.clearInvocations(auditLogger);
        given(queryService.detail(DRAFT_ID)).willReturn(after, after);
        service.update(ACTOR, DRAFT_ID, updateRequest(TODAY, "오후 납품", line(15L, 3, null)));
        verifyNoInteractions(auditLogger);
    }

    @Test
    @DisplayName("감사 로그 삭제: DELETE · 지우기 전 값(판매번호·거래처·합계·품목 수)으로, 삭제 뒤에 기록")
    void auditDelete() {
        given(queryService.detail(DRAFT_ID)).willReturn(response(DRAFT_ID, "SO-201", SalesOrderStatus.DRAFT, "C-0003", TODAY, "5000",
                null, List.of(item(1, 15L, "6N", 5))));

        service.delete(ACTOR, DRAFT_ID);

        ArgumentCaptor<AuditChanges> detailCaptor = ArgumentCaptor.forClass(AuditChanges.class);
        InOrder order = inOrder(orderMapper, auditLogger);
        order.verify(orderMapper).deleteDraft(DRAFT_ID);
        order.verify(auditLogger).record(eq(ACTOR), eq(AuditAction.DELETE), eq(AuditTargetType.SALES_ORDER), eq(DRAFT_ID), detailCaptor.capture());
        assertThat(detailCaptor.getValue().toMap()).containsEntry("totalAmount", new BigDecimal("5000")).containsEntry("itemCount", 1);
    }

    @Test
    @DisplayName("감사 로그 확정·취소: CONFIRM(상태 DRAFT→CONFIRMED) / CANCEL(CONFIRMED→CANCELED, 사유) — 재고·상태 저장 뒤에 같은 트랜잭션으로")
    void auditConfirmAndCancel() {
        given(orderMapper.findItems(anyLong())).willReturn(List.of(item(1, 15L, "6N", 1)));
        given(queryService.detail(DRAFT_ID)).willReturn(response(DRAFT_ID, "SO-201", SalesOrderStatus.CONFIRMED, "C-0003", TODAY, "1000",
                null, List.of(item(1, 15L, "6N", 1))));
        given(queryService.detail(CONFIRMED_ID)).willReturn(response(CONFIRMED_ID, "SO-202", SalesOrderStatus.CANCELED, "C-0003", TODAY,
                "1000", null, List.of(item(1, 15L, "6N", 1))));

        service.changeStatus(ACTOR, false, DRAFT_ID, new SalesOrderStatusRequest(SalesOrderStatus.CONFIRMED, null));
        service.changeStatus(ACTOR, false, CONFIRMED_ID, new SalesOrderStatusRequest(SalesOrderStatus.CANCELED, " 주문 취소 "));

        ArgumentCaptor<AuditChanges> confirm = ArgumentCaptor.forClass(AuditChanges.class);
        InOrder order = inOrder(orderMapper, auditLogger);
        order.verify(orderMapper).confirm(DRAFT_ID, OffsetDateTime.now(CLOCK), ACTOR);
        order.verify(auditLogger).record(eq(ACTOR), eq(AuditAction.CONFIRM), eq(AuditTargetType.SALES_ORDER), eq(DRAFT_ID), confirm.capture());
        assertThat(confirm.getValue().toMap()).containsEntry("changes",
                Map.of("status", Map.of("before", SalesOrderStatus.DRAFT, "after", SalesOrderStatus.CONFIRMED))).doesNotContainKey("cancelReason");
        ArgumentCaptor<AuditChanges> cancel = ArgumentCaptor.forClass(AuditChanges.class);
        verify(auditLogger).record(eq(ACTOR), eq(AuditAction.CANCEL), eq(AuditTargetType.SALES_ORDER), eq(CONFIRMED_ID), cancel.capture());
        assertThat(cancel.getValue().toMap()).containsEntry("cancelReason", "주문 취소");
    }

    @Test
    @DisplayName("감사 로그: 업무가 실패하면(남의 판매 취소 403, 재고 부족 409) 기록하지 않는다")
    void auditSkipsFailedChanges() {
        given(orderMapper.lockById(204L)).willReturn(Optional.of(locked(204L, SalesOrderStatus.CONFIRMED, 99L)));
        assertThatThrownBy(() -> service.changeStatus(ACTOR, false, 204L,
                new SalesOrderStatusRequest(SalesOrderStatus.CANCELED, "남의 것"))).isInstanceOf(BusinessException.class);

        given(orderMapper.findItems(DRAFT_ID)).willReturn(List.of(item(1, 15L, "6N", 10)));
        willThrow(new BusinessException(ErrorCode.INSUFFICIENT_STOCK)).given(inventoryCommandService)
                .saleOut(anyLong(), any(), any(), anyLong());
        assertThatThrownBy(() -> service.changeStatus(ACTOR, false, DRAFT_ID,
                new SalesOrderStatusRequest(SalesOrderStatus.CONFIRMED, null))).isInstanceOf(BusinessException.class);

        verifyNoInteractions(auditLogger);
    }

    /** 감사 로그 확인용 판매 상세 (거래처 3 "헤어살롱 봄") */
    private static SalesOrderResponse response(long orderId, String orderNo, SalesOrderStatus status, String customerCode,
                                               LocalDate orderDate, String total, String memo, List<SalesOrderItemResponse> items) {
        BigDecimal t = new BigDecimal(total);
        return new SalesOrderResponse(orderId, orderNo, status, CUSTOMER, customerCode, "헤어살롱 봄", orderDate, t, t, BigDecimal.ZERO,
                memo, null, null, null, null, null, null, null, null, items);
    }

    /** 잠근 판매 행 (판매번호 = "SO-" + ID, 거래처 3) */
    private static SalesOrderLockRow locked(long orderId, SalesOrderStatus status, Long createdBy) {
        return new SalesOrderLockRow(orderId, "SO-" + orderId, status, CUSTOMER, createdBy);
    }

    /** 저장된 품목 한 줄 — 옵션 코드 "SKU-{id}", 상품명 "스냅 상품" */
    private static SalesOrderItemResponse item(int lineNo, long skuId, String optionName, int quantity) {
        return new SalesOrderItemResponse(lineNo, skuId, "SKU-" + skuId, "스냅 상품", optionName, null, "EA", quantity,
                new BigDecimal("1000"), new BigDecimal("1000"), new BigDecimal(1000L * quantity));
    }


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
