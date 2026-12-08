package com.hairlounge.mirae.domain.sales.mapper;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * 대시보드 매출 요약 집계 한 줄 — T07-01 ({@link SalesStatisticsMapper#summary}).
 *
 * <p>매출·건수는 확정 판매만, 판매일 기준 (2026-12-08 사용자 결정 — 판매 목록 합계와 같은 기준).</p>
 *
 * @param baseDate              기준일 (오늘, 한국 날짜)
 * @param todaySales            오늘 매출
 * @param todayCount            오늘 확정 판매 수
 * @param monthSales            이번 달 1일 ~ 오늘 매출
 * @param monthCount            이번 달 확정 판매 수
 * @param prevMonthSameDaySales 전월 1일 ~ 전월 같은 날(없으면 말일) 매출
 * @param prevMonthSameDayCount 전월 같은 기간 확정 판매 수
 * @param draftCount            임시 저장(미확정) 판매 수 — 날짜 무관 전체
 */
public record SalesSummaryRow(
        LocalDate baseDate,
        BigDecimal todaySales,
        long todayCount,
        BigDecimal monthSales,
        long monthCount,
        BigDecimal prevMonthSameDaySales,
        long prevMonthSameDayCount,
        long draftCount) {
}
