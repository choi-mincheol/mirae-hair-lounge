package com.hairlounge.mirae.domain.dashboard.dto;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * 대시보드 요약 — T07-01 (F-DSH-01·04, 설계: docs/menus/M07-dashboard.md 1·3장).
 *
 * <p>매출·건수는 확정 판매만, 판매일 기준. 관리자 할 일(잠긴 계정·90일 미접속)은 <b>관리자에게만</b> 담는다 —
 * 일반 사용자 응답에는 이 칸이 아예 없다 ({@code NON_NULL}, 2026-12-08 사용자 결정).</p>
 *
 * @param baseDate              기준일 (오늘, 한국 날짜)
 * @param todaySales            오늘 매출
 * @param todayCount            오늘 확정 판매 수
 * @param monthSales            이번 달(1일~오늘) 매출
 * @param monthCount            이번 달 확정 판매 수
 * @param prevMonthSameDaySales 전월 같은 기간(전월 1일~같은 날, 없으면 말일) 매출 — 증감률은 화면이 계산
 * @param prevMonthSameDayCount 전월 같은 기간 확정 판매 수
 * @param draftCount            미확정(임시 저장) 판매 수 — 날짜 무관
 * @param lowStockCount         재고 부족 옵션 수 — 재고 화면 "안전재고 미달" 과 같은 기준 (판매중지 옵션 포함)
 * @param lockedUserCount       (관리자만) 잠긴 계정 수
 * @param inactiveUserCount     (관리자만) 90일 이상 접속하지 않은 사용 중(ACTIVE) 계정 수 (ISMS A-12)
 */
public record DashboardSummaryResponse(
        LocalDate baseDate,
        BigDecimal todaySales,
        long todayCount,
        BigDecimal monthSales,
        long monthCount,
        BigDecimal prevMonthSameDaySales,
        long prevMonthSameDayCount,
        long draftCount,
        long lowStockCount,
        @JsonInclude(JsonInclude.Include.NON_NULL) Long lockedUserCount,
        @JsonInclude(JsonInclude.Include.NON_NULL) Long inactiveUserCount) {
}
