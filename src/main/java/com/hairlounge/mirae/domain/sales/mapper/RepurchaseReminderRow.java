package com.hairlounge.mirae.domain.sales.mapper;

import java.time.LocalDate;

/**
 * 재구매 예상일이 다가온 거래처 한 줄 (T09-03 — {@code SalesStatisticsMapper#repurchaseCandidates} 결과).
 * 남은 날 계산·자르기는 서비스가 한다.
 *
 * @param purchaseCount   기간 안 구매 횟수 (같은 날 여러 판매는 1회)
 * @param avgIntervalDays 평균 구매 간격 (일, 반올림)
 * @param lastOrderDate   마지막 구매일
 * @param expectedDate    다음 구매 예상일 = 마지막 구매일 + 평균 간격
 * @param mainProductName 기간 중 가장 여러 번 산 상품 (같으면 금액 큰 것), 없으면 null
 */
public record RepurchaseReminderRow(long customerId, String customerCode, String salonName, String salonTel,
                                    int purchaseCount, int avgIntervalDays, LocalDate lastOrderDate, LocalDate expectedDate,
                                    String mainProductName) {
}
