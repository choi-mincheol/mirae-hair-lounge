package com.hairlounge.mirae.domain.receivable.service;

import com.hairlounge.mirae.domain.receivable.domain.ReceiptMethod;
import com.hairlounge.mirae.domain.receivable.domain.ReceiptSortColumn;
import com.hairlounge.mirae.domain.receivable.dto.ReceiptPageResponse;
import com.hairlounge.mirae.domain.receivable.dto.ReceiptResponse;
import com.hairlounge.mirae.domain.receivable.mapper.ReceiptMapper;
import com.hairlounge.mirae.domain.receivable.mapper.ReceiptSearchCondition;
import com.hairlounge.mirae.global.common.PageRequest;
import com.hairlounge.mirae.global.common.Sort;
import com.hairlounge.mirae.global.common.SortDirection;
import com.hairlounge.mirae.global.error.BusinessException;
import com.hairlounge.mirae.global.error.ErrorCode;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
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
 * 수금 내역·한 건 조회 서비스 단위 테스트 (T09-01 — F-RCV-03).
 */
class ReceiptQueryServiceTest {

    private final ReceiptMapper mapper = mock(ReceiptMapper.class);
    private final ReceiptQueryService service = new ReceiptQueryService(mapper);

    @Test
    @DisplayName("검색: 검색어 이스케이프·조건 전달, 정렬 파싱(금액 오름차순), 페이지 + 조건 전체 합계")
    void search() {
        LocalDate from = LocalDate.of(2026, 12, 1);
        LocalDate to = LocalDate.of(2026, 12, 31);
        ReceiptSearchCondition expected = new ReceiptSearchCondition("봄\\%", 10L, ReceiptMethod.CASH, from, to);
        ReceiptResponse row = new ReceiptResponse(1L, 10L, "C-0010", "봄%", from, new BigDecimal("1000"), ReceiptMethod.CASH, null,
                "담당", OffsetDateTime.now());
        given(mapper.count(expected)).willReturn(21L);
        given(mapper.search(expected, new Sort<>(ReceiptSortColumn.AMOUNT, SortDirection.ASC), 20, 20L)).willReturn(List.of(row));
        given(mapper.sumAmount(expected)).willReturn(new BigDecimal("777000"));

        ReceiptPageResponse page = service.search(" 봄% ", 10L, ReceiptMethod.CASH, from, to, new PageRequest(1, 20), "amount,asc");

        assertThat(page.content()).containsExactly(row);
        assertThat(page.page()).isEqualTo(1);
        assertThat(page.totalElements()).isEqualTo(21);
        assertThat(page.totalPages()).isEqualTo(2);
        assertThat(page.amountTotal()).isEqualByComparingTo("777000");
    }

    @Test
    @DisplayName("검색: 결과가 0건이면 목록 조회를 생략하고 합계 0 / 기본 정렬은 수금일 최신순")
    void searchEmptyAndDefaultSort() {
        given(mapper.count(any())).willReturn(0L);
        given(mapper.sumAmount(any())).willReturn(BigDecimal.ZERO);

        ReceiptPageResponse page = service.search(null, null, null, null, null, new PageRequest(0, 20), null);

        assertThat(page.content()).isEmpty();
        assertThat(page.amountTotal()).isEqualByComparingTo("0");
        verify(mapper, never()).search(any(), any(), anyInt(), anyLong());
        assertThat(ReceiptQueryService.DEFAULT_SORT).isEqualTo(new Sort<>(ReceiptSortColumn.RECEIPT_DATE, SortDirection.DESC));
    }

    @Test
    @DisplayName("검색 400: 시작일 > 종료일(from), 기간 1년 초과(to), 허용 외 정렬 — Mapper 를 부르지 않음 / 1년 딱 맞으면 허용")
    void searchInvalid() {
        LocalDate d = LocalDate.of(2026, 12, 9);
        assertThatThrownBy(() -> service.search(null, null, null, d, d.minusDays(1), new PageRequest(0, 20), null))
                .isInstanceOfSatisfying(BusinessException.class, e -> assertThat(e.getErrors().get(0).field()).isEqualTo("from"));
        assertThatThrownBy(() -> service.search(null, null, null, d, d.plusYears(1).plusDays(1), new PageRequest(0, 20), null))
                .isInstanceOfSatisfying(BusinessException.class, e -> assertThat(e.getErrors().get(0).field()).isEqualTo("to"));
        assertThatThrownBy(() -> service.search(null, null, null, null, null, new PageRequest(0, 20), "memo,asc"))
                .extracting(e -> ((BusinessException) e).getErrorCode()).isEqualTo(ErrorCode.INVALID_INPUT);
        verifyNoInteractions(mapper);

        given(mapper.sumAmount(any())).willReturn(BigDecimal.ZERO);
        service.search(null, null, null, d, d.plusYears(1), new PageRequest(0, 20), null);
    }

    @Test
    @DisplayName("한 건: 있으면 응답, 없거나 삭제됨 404 RECEIPT_NOT_FOUND / 거래처별 존재는 Mapper 결과 그대로")
    void detailAndExists() {
        given(mapper.findById(5L)).willReturn(Optional.empty());
        assertThatThrownBy(() -> service.detail(5L))
                .extracting(e -> ((BusinessException) e).getErrorCode()).isEqualTo(ErrorCode.RECEIPT_NOT_FOUND);

        given(mapper.existsByCustomer(10L)).willReturn(true);
        assertThat(service.existsByCustomer(10L)).isTrue();
        assertThat(service.existsByCustomer(11L)).isFalse();
    }
}
