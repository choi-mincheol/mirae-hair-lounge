package com.hairlounge.mirae.domain.sales.service;

import com.hairlounge.mirae.domain.sales.dto.SalesStatisticsResponse;
import com.hairlounge.mirae.domain.sales.mapper.SalesStatisticsMapper;
import com.hairlounge.mirae.domain.sales.mapper.SalesSummaryRow;
import com.hairlounge.mirae.global.error.BusinessException;
import com.hairlounge.mirae.global.error.ErrorCode;
import com.hairlounge.mirae.global.error.FieldErrorDetail;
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
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

/**
 * {@link SalesStatisticsQueryService} 단위 테스트 — 요약 기간 계산(한국 날짜·전월 말일), 통계 기본값·묶음 기준·입력 검사. (T07-01)
 */
class SalesStatisticsQueryServiceTest {

    private final SalesStatisticsMapper mapper = mock(SalesStatisticsMapper.class);

    /** 한국 시각 기준 서비스 (UTC 시각을 주면 BusinessTime 이 한국 날짜로 바꾼다) */
    private SalesStatisticsQueryService serviceAt(String utcInstant) {
        return new SalesStatisticsQueryService(mapper, Clock.fixed(Instant.parse(utcInstant), ZoneOffset.UTC));
    }

    private final SalesStatisticsQueryService service = serviceAt("2026-12-08T03:00:00Z"); // 한국 2026-12-08 12:00

    @Test
    @DisplayName("요약: 오늘(한국 날짜)·이번 달 1일·전월 1일·전월 같은 날을 SQL 에 넘긴다 (12/8 → 11/1~11/8)")
    void summaryPeriods() {
        SalesSummaryRow row = new SalesSummaryRow(LocalDate.of(2026, 12, 8), BigDecimal.ZERO, 0, BigDecimal.ZERO, 0, BigDecimal.ZERO, 0, 0);
        given(mapper.summary(LocalDate.of(2026, 12, 8), LocalDate.of(2026, 12, 1), LocalDate.of(2026, 11, 1), LocalDate.of(2026, 11, 8)))
                .willReturn(row);

        assertThat(service.summary()).isSameAs(row);
    }

    @Test
    @DisplayName("요약: 전월에 같은 날이 없으면 전월 말일까지 (3/31 → 2/1~2/28), 한국 자정을 넘긴 UTC 시각도 한국 날짜로")
    void summaryShortPreviousMonth() {
        // UTC 3/30 15:30 = 한국 3/31 00:30
        serviceAt("2026-03-30T15:30:00Z").summary();

        verify(mapper).summary(LocalDate.of(2026, 3, 31), LocalDate.of(2026, 3, 1), LocalDate.of(2026, 2, 1), LocalDate.of(2026, 2, 28));
    }

    @Test
    @DisplayName("통계 기본값: 기간·groupBy 를 비우면 이번 달 1일~오늘 일별")
    void defaults() {
        List<SalesStatisticsResponse> rows = List.of(new SalesStatisticsResponse("2026-12-01", null, BigDecimal.TEN, 1));
        given(mapper.daily(LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 8))).willReturn(rows);

        assertThat(service.statistics(null, null, null, null)).isSameAs(rows);
    }

    @Test
    @DisplayName("통계: product → 상품별 기본 상위 5, customer → 거래처별 limit 그대로, 공백 섞인 값도 허용")
    void groupByAndLimit() {
        LocalDate from = LocalDate.of(2026, 11, 1);
        LocalDate to = LocalDate.of(2026, 11, 30);

        service.statistics(from, to, "product", null);
        service.statistics(from, to, " customer ", 10);

        verify(mapper).byProduct(from, to, 5);
        verify(mapper).byCustomer(from, to, 10);
    }

    @Test
    @DisplayName("통계: 기간 정확히 1년은 허용, limit 1·100 허용")
    void boundaries() {
        LocalDate from = LocalDate.of(2025, 12, 8);
        service.statistics(from, from.plusYears(1), "day", null);
        service.statistics(from, from, "customer", 1);
        service.statistics(from, from, "customer", 100);

        verify(mapper).daily(from, from.plusYears(1));
        verify(mapper).byCustomer(from, from, 1);
        verify(mapper).byCustomer(from, from, 100);
    }

    @Test
    @DisplayName("통계 400: 허용 외 groupBy(대문자 포함), limit 0·101, 한쪽 날짜만, 시작일 > 종료일, 1년 초과 — SQL 은 부르지 않는다")
    void invalidInputs() {
        LocalDate d = LocalDate.of(2026, 11, 1);
        assertInvalid(() -> service.statistics(d, d, "week", null), "groupBy");
        assertInvalid(() -> service.statistics(d, d, "DAY", null), "groupBy");
        assertInvalid(() -> service.statistics(d, d, "product", 0), "limit");
        assertInvalid(() -> service.statistics(d, d, "product", 101), "limit");
        assertInvalid(() -> service.statistics(d, null, "day", null), "to");
        assertInvalid(() -> service.statistics(null, d, "day", null), "from");
        assertInvalid(() -> service.statistics(d, d.minusDays(1), "day", null), "from");
        assertInvalid(() -> service.statistics(d, d.plusYears(1).plusDays(1), "day", null), "to");

        verifyNoInteractions(mapper);
    }

    @Test
    @DisplayName("통계: 일별에는 limit 을 써도 검사만 하고 SQL 에 넘기지 않는다 (모든 날이 나온다)")
    void dailyIgnoresLimit() {
        LocalDate d = LocalDate.of(2026, 11, 1);
        service.statistics(d, d.plusDays(2), "day", 3);

        verify(mapper).daily(d, d.plusDays(2));
        verify(mapper, never()).byProduct(any(), any(), anyInt());
    }

    private static void assertInvalid(Runnable call, String field) {
        assertThatThrownBy(call::run)
                .isInstanceOfSatisfying(BusinessException.class, e -> {
                    assertThat(e.getErrorCode()).isEqualTo(ErrorCode.INVALID_INPUT);
                    assertThat(e.getErrors()).extracting(FieldErrorDetail::field).containsExactly(field);
                });
    }
}
