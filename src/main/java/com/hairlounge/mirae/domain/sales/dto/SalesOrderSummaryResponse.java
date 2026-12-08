package com.hairlounge.mirae.domain.sales.dto;

import com.hairlounge.mirae.domain.sales.domain.SalesOrderStatus;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;

/**
 * 판매 목록 한 줄 (T06-02 — F-SAL-02). Mapper 가 바로 매핑한다.
 *
 * @param itemCount     품목 줄 수
 * @param createdByName 등록자 이름
 */
public record SalesOrderSummaryResponse(
        long orderId,
        String orderNo,
        LocalDate orderDate,
        SalesOrderStatus status,
        long customerId,
        String customerCode,
        String salonName,
        BigDecimal totalAmount,
        int itemCount,
        String createdByName,
        OffsetDateTime createdAt) {
}
