package com.hairlounge.mirae.domain.sales.dto;

import com.hairlounge.mirae.domain.sales.domain.SalesOrderStatus;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * 판매 응답 (T06-01 등록 결과 — 상세 조회는 T06-02 에서 같은 형식으로).
 *
 * @param orderNo      판매번호 SO-yyyyMMdd-0001
 * @param customerCode 거래처 코드 (C-0001)
 * @param salonName    상호 (개인정보 아님)
 * @param totalAmount  합계 (부가세 포함) = Σ 품목 금액
 * @param supplyAmount 공급가액 = round(합계 / 1.1)
 * @param vatAmount    세액 = 합계 − 공급가액
 */
public record SalesOrderResponse(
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
        List<SalesOrderItemResponse> items) {
}
