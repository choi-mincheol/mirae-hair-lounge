package com.hairlounge.mirae.domain.sales.service;

import com.hairlounge.mirae.domain.sales.domain.SalesOrderSortColumn;
import com.hairlounge.mirae.domain.sales.domain.SalesOrderStatus;
import com.hairlounge.mirae.domain.sales.dto.SalesOrderItemResponse;
import com.hairlounge.mirae.domain.sales.dto.SalesOrderPageResponse;
import com.hairlounge.mirae.domain.sales.dto.SalesOrderResponse;
import com.hairlounge.mirae.domain.sales.dto.SalesOrderSummaryResponse;
import com.hairlounge.mirae.domain.sales.mapper.SalesOrderDetailRow;
import com.hairlounge.mirae.domain.sales.mapper.SalesOrderMapper;
import com.hairlounge.mirae.domain.sales.mapper.SalesOrderSearchCondition;
import com.hairlounge.mirae.domain.sales.mapper.SalesOrderTotals;
import com.hairlounge.mirae.global.common.PageRequest;
import com.hairlounge.mirae.global.common.Sort;
import com.hairlounge.mirae.global.common.SortDirection;
import com.hairlounge.mirae.global.error.BusinessException;
import com.hairlounge.mirae.global.error.ErrorCode;
import com.hairlounge.mirae.global.error.FieldErrorDetail;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

/**
 * {@link SalesOrderQueryService} 단위 테스트 — 조건 정리(검색어 이스케이프·판매일 그대로), 기본 정렬, 기간 검증, 0건 생략,
 * 합계 포함 페이지 응답, 상세 404, 거래처별 존재. (T06-02 — F-SAL-02·03)
 */
class SalesOrderQueryServiceTest {

    private static final SalesOrderTotals TOTALS = new SalesOrderTotals(new BigDecimal("1250000"), new BigDecimal("90000"));

    private final SalesOrderMapper mapper = mock(SalesOrderMapper.class);
    private final SalesOrderQueryService service = new SalesOrderQueryService(mapper);

    @Test
    @DisplayName("조건 정리: 검색어 이스케이프, 판매일 기간은 날짜 그대로(시간대 변환 없음), 정렬·페이지 전달, 응답에 조건 전체 합계")
    void searchCondition() {
        SalesOrderSearchCondition expected = new SalesOrderSearchCondition("50\\%", 3L, SalesOrderStatus.CONFIRMED,
                LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 31));
        Sort<SalesOrderSortColumn> sort = new Sort<>(SalesOrderSortColumn.TOTAL_AMOUNT, SortDirection.ASC);
        SalesOrderSummaryResponse row = summary(101L);
        given(mapper.count(expected)).willReturn(25L);
        given(mapper.search(expected, sort, 10, 20)).willReturn(List.of(row));
        given(mapper.totals(expected)).willReturn(TOTALS);

        SalesOrderPageResponse page = service.search("50%", 3L, SalesOrderStatus.CONFIRMED, LocalDate.of(2026, 12, 1),
                LocalDate.of(2026, 12, 31), new PageRequest(2, 10), "totalAmount,asc");

        assertThat(page.content()).containsExactly(row);
        assertThat(page.page()).isEqualTo(2);
        assertThat(page.size()).isEqualTo(10);
        assertThat(page.totalElements()).isEqualTo(25);
        assertThat(page.totalPages()).isEqualTo(3);
        assertThat(page.confirmedTotal()).isEqualByComparingTo("1250000");
        assertThat(page.draftTotal()).isEqualByComparingTo("90000");
    }

    @Test
    @DisplayName("조건 없음: 모두 null(공백 검색어 포함), 기본 정렬 판매일 내림차순 / 0건이면 목록 조회 생략(합계는 조회)")
    void emptyConditionAndDefaultSort() {
        SalesOrderSearchCondition none = new SalesOrderSearchCondition(null, null, null, null, null);
        given(mapper.count(none)).willReturn(0L);
        given(mapper.totals(none)).willReturn(new SalesOrderTotals(BigDecimal.ZERO, BigDecimal.ZERO));

        SalesOrderPageResponse page = service.search("   ", null, null, null, null, new PageRequest(0, 20), null);

        assertThat(page.content()).isEmpty();
        assertThat(page.totalPages()).isZero();
        assertThat(page.confirmedTotal()).isEqualByComparingTo("0");
        verify(mapper, never()).search(any(), any(), anyInt(), anyLong());
        assertThat(SalesOrderQueryService.DEFAULT_SORT)
                .isEqualTo(new Sort<>(SalesOrderSortColumn.ORDER_DATE, SortDirection.DESC));

        given(mapper.count(none)).willReturn(1L);
        service.search(null, null, null, null, null, new PageRequest(0, 20), null);
        verify(mapper).search(none, SalesOrderQueryService.DEFAULT_SORT, 20, 0);
    }

    @Test
    @DisplayName("기간 오류 400: 시작일 > 종료일(from), 1년 초과(to) — 정확히 1년은 허용, 한쪽만 주면 검사 안 함")
    void periodValidation() {
        given(mapper.totals(any())).willReturn(TOTALS);
        PageRequest page = new PageRequest(0, 20);

        assertThatThrownBy(() -> service.search(null, null, null, LocalDate.of(2026, 12, 2), LocalDate.of(2026, 12, 1), page, null))
                .isInstanceOfSatisfying(BusinessException.class, e -> {
                    assertThat(e.getErrorCode()).isEqualTo(ErrorCode.INVALID_INPUT);
                    assertThat(e.getErrors()).extracting(FieldErrorDetail::field).containsExactly("from");
                });
        assertThatThrownBy(() -> service.search(null, null, null, LocalDate.of(2026, 1, 1), LocalDate.of(2027, 1, 2), page, null))
                .isInstanceOfSatisfying(BusinessException.class, e ->
                        assertThat(e.getErrors()).extracting(FieldErrorDetail::field).containsExactly("to"));
        service.search(null, null, null, LocalDate.of(2026, 1, 1), LocalDate.of(2027, 1, 1), page, null);
        service.search(null, null, null, LocalDate.of(2020, 1, 1), null, page, null);
        service.search(null, null, null, null, LocalDate.of(2030, 1, 1), page, null);
    }

    @Test
    @DisplayName("허용하지 않는 정렬 컬럼 → 400 (Mapper 호출 안 함)")
    void invalidSort() {
        assertThatThrownBy(() -> service.search(null, null, null, null, null, new PageRequest(0, 20), "memo,asc"))
                .isInstanceOfSatisfying(BusinessException.class, e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.INVALID_INPUT));
        verifyNoInteractions(mapper);
    }

    @Test
    @DisplayName("상세: 머리 정보 + 품목으로 응답 / 없으면 404 SALES_ORDER_NOT_FOUND (품목 조회 안 함)")
    void detail() {
        OffsetDateTime at = OffsetDateTime.of(2026, 12, 8, 1, 0, 0, 0, ZoneOffset.UTC);
        given(mapper.findDetail(101L)).willReturn(Optional.of(new SalesOrderDetailRow(101L, "SO-20261208-0001",
                SalesOrderStatus.CONFIRMED, 3L, "C-0003", "헤어살롱 봄", LocalDate.of(2026, 12, 8), new BigDecimal("11000"),
                new BigDecimal("10000"), new BigDecimal("1000"), "메모", at, "김등록", at, at.plusHours(1), "이확정",
                null, null, null)));
        SalesOrderItemResponse item = new SalesOrderItemResponse(1, 15L, "DYE-001-01", "염모제", "6N", "100ml", "BOTTLE", 1,
                new BigDecimal("11000"), new BigDecimal("11000"), new BigDecimal("11000"));
        given(mapper.findItems(101L)).willReturn(List.of(item));

        SalesOrderResponse res = service.detail(101L);

        assertThat(res).extracting(SalesOrderResponse::orderId, SalesOrderResponse::orderNo, SalesOrderResponse::status,
                        SalesOrderResponse::customerCode, SalesOrderResponse::createdByName, SalesOrderResponse::confirmedByName,
                        SalesOrderResponse::confirmedAt, SalesOrderResponse::canceledAt)
                .containsExactly(101L, "SO-20261208-0001", SalesOrderStatus.CONFIRMED, "C-0003", "김등록", "이확정", at.plusHours(1), null);
        assertThat(res.items()).extracting(SalesOrderItemResponse::skuId).containsExactly(15L);

        given(mapper.findDetail(999L)).willReturn(Optional.empty());
        assertThatThrownBy(() -> service.detail(999L))
                .isInstanceOfSatisfying(BusinessException.class, e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.SALES_ORDER_NOT_FOUND));
        verify(mapper, never()).findItems(999L);
    }

    @Test
    @DisplayName("거래처별 판매 존재 여부는 Mapper 결과 그대로")
    void existsByCustomer() {
        given(mapper.existsByCustomer(3L)).willReturn(true);

        assertThat(service.existsByCustomer(3L)).isTrue();
        assertThat(service.existsByCustomer(4L)).isFalse();
    }

    private static SalesOrderSummaryResponse summary(long orderId) {
        return new SalesOrderSummaryResponse(orderId, "SO-20261208-0001", LocalDate.of(2026, 12, 8), SalesOrderStatus.DRAFT,
                3L, "C-0003", "헤어살롱 봄", new BigDecimal("11000"), 1, "김등록", OffsetDateTime.now(ZoneOffset.UTC));
    }
}
