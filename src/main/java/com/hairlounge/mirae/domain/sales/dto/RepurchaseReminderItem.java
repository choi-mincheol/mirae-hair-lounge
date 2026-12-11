package com.hairlounge.mirae.domain.sales.dto;

import com.hairlounge.mirae.domain.sales.mapper.RepurchaseReminderRow;
import com.hairlounge.mirae.global.util.Masking;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;

/**
 * "이번 주 연락할 미용실" 한 줄 (T09-03 — 대시보드, 설계: docs/menus/M07-dashboard.md 3.3).
 * 연락처는 매장 전화만(하이픈 붙여 — 거래처 목록과 같은 표기) — 대표자 휴대폰(개인정보)은 넣지 않는다.
 *
 * @param daysUntil 기준일부터 예상일까지 남은 날 (0 = 오늘, 음수 = 그만큼 지남)
 */
public record RepurchaseReminderItem(long customerId, String customerCode, String salonName, String salonTel,
                                     int purchaseCount, int avgIntervalDays, LocalDate lastOrderDate, LocalDate expectedDate,
                                     long daysUntil, String mainProductName) {

    /** 집계 행 + 기준일 → 응답 한 줄 */
    public static RepurchaseReminderItem of(RepurchaseReminderRow row, LocalDate baseDate) {
        return new RepurchaseReminderItem(row.customerId(), row.customerCode(), row.salonName(), Masking.formatPhone(row.salonTel()),
                row.purchaseCount(), row.avgIntervalDays(), row.lastOrderDate(), row.expectedDate(),
                ChronoUnit.DAYS.between(baseDate, row.expectedDate()), row.mainProductName());
    }
}
