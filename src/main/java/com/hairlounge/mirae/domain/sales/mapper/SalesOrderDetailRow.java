package com.hairlounge.mirae.domain.sales.mapper;

import com.hairlounge.mirae.domain.sales.domain.SalesOrderStatus;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;

/**
 * 판매 상세 머리 정보 + 처리자 이름 (T06-02). 품목은 따로 읽는다 ({@code SalesOrderMapper#findItems}).
 * 처리자 이름은 사용자 테이블을 조인해 읽는다 (사용자는 물리 삭제하지 않음 — 없으면 null).
 */
public record SalesOrderDetailRow(
        long orderId,
        String orderNo,
        SalesOrderStatus status,
        long customerId,
        String customerCode,
        String salonName,
        LocalDate orderDate,
        BigDecimal totalAmount,
        BigDecimal supplyAmount,
        BigDecimal vatAmount,
        String memo,
        OffsetDateTime createdAt,
        String createdByName,
        OffsetDateTime updatedAt,
        OffsetDateTime confirmedAt,
        String confirmedByName,
        OffsetDateTime canceledAt,
        String canceledByName,
        String cancelReason) {
}
