package com.hairlounge.mirae.domain.receivable.service;

import com.hairlounge.mirae.domain.customer.domain.CustomerStatus;
import com.hairlounge.mirae.domain.receivable.domain.ReceivableSortColumn;
import com.hairlounge.mirae.domain.receivable.dto.ReceivablePageResponse;
import com.hairlounge.mirae.domain.receivable.dto.ReceivableResponse;
import com.hairlounge.mirae.domain.receivable.mapper.ReceivableMapper;
import com.hairlounge.mirae.domain.receivable.mapper.ReceivableSearchCondition;
import com.hairlounge.mirae.domain.receivable.mapper.ReceivableTotals;
import com.hairlounge.mirae.global.common.PageRequest;
import com.hairlounge.mirae.global.common.Sort;
import com.hairlounge.mirae.global.common.SortDirection;
import com.hairlounge.mirae.global.error.BusinessException;
import com.hairlounge.mirae.global.error.ErrorCode;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;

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
 * 미수금 현황 서비스 단위 테스트 (T09-01 — F-RCV-01). 시계는 UTC 2026-12-08 16:00 = 한국 2026-12-09 01:00 으로 고정
 * (기준일 기본값이 UTC 날짜가 아닌 한국 날짜인지 확인).
 */
class ReceivableQueryServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-08T16:00:00Z");
    private static final ReceivableTotals TOTALS = new ReceivableTotals(new BigDecimal("150000"), new BigDecimal("60000"),
            new BigDecimal("90000"));

    private final ReceivableMapper mapper = mock(ReceivableMapper.class);
    private final ReceivableQueryService service = new ReceivableQueryService(mapper, Clock.fixed(NOW, ZoneOffset.UTC));

    @Test
    @DisplayName("기준일이 없으면 오늘(한국 날짜 2026-12-09) — 응답에 적용 기준일·조건 전체 합계, 기본 정렬은 미수금 큰 순")
    void defaultAsOfIsKoreanToday() {
        ReceivableSearchCondition expected = new ReceivableSearchCondition(LocalDate.of(2026, 12, 9), null, true);
        ReceivableResponse row = new ReceivableResponse(1L, "C-0001", "헤어살롱 봄", CustomerStatus.ACTIVE, new BigDecimal("150000"),
                new BigDecimal("60000"), new BigDecimal("90000"), LocalDate.of(2026, 12, 7));
        given(mapper.count(expected)).willReturn(1L);
        given(mapper.search(expected, new Sort<>(ReceivableSortColumn.OUTSTANDING, SortDirection.DESC), 20, 0L)).willReturn(List.of(row));
        given(mapper.totals(expected)).willReturn(TOTALS);

        ReceivablePageResponse page = service.search(null, "  ", true, new PageRequest(0, 20), null);

        assertThat(page.asOf()).isEqualTo(LocalDate.of(2026, 12, 9));
        assertThat(page.content()).containsExactly(row);
        assertThat(page.salesTotal()).isEqualByComparingTo("150000");
        assertThat(page.receiptTotal()).isEqualByComparingTo("60000");
        assertThat(page.outstandingTotal()).isEqualByComparingTo("90000");
    }

    @Test
    @DisplayName("기준일·검색어(이스케이프)·잔액 조건·정렬(최근 수금일 오름차순)을 그대로 넘긴다 / 0건이면 목록 조회 생략")
    void passesCondition() {
        LocalDate asOf = LocalDate.of(2026, 11, 30);
        ReceivableSearchCondition expected = new ReceivableSearchCondition(asOf, "봄\\_", false);
        given(mapper.count(expected)).willReturn(0L);
        given(mapper.totals(expected)).willReturn(new ReceivableTotals(BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO));

        ReceivablePageResponse page = service.search(asOf, "봄_", false, new PageRequest(0, 20), "lastReceiptDate,asc");

        assertThat(page.asOf()).isEqualTo(asOf);
        assertThat(page.content()).isEmpty();
        verify(mapper, never()).search(any(), any(), anyInt(), anyLong());
    }

    @Test
    @DisplayName("허용 외 정렬은 400 INVALID_INPUT — Mapper 를 부르지 않음")
    void invalidSort() {
        assertThatThrownBy(() -> service.search(null, null, true, new PageRequest(0, 20), "customerId,asc"))
                .extracting(e -> ((BusinessException) e).getErrorCode()).isEqualTo(ErrorCode.INVALID_INPUT);
        verifyNoInteractions(mapper);
    }
}
