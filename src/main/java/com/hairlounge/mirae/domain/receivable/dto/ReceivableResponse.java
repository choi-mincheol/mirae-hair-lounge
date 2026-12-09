package com.hairlounge.mirae.domain.receivable.dto;

import com.hairlounge.mirae.domain.customer.domain.CustomerStatus;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * 미수금 현황 한 줄 — 거래처 하나 (T09-01 — F-RCV-01). Mapper 가 바로 매핑한다.
 *
 * @param status          거래 상태 (거래중지 거래처도 미수금이 있으면 보인다)
 * @param salesTotal      기준일까지의 확정 판매 합계 (부가세 포함)
 * @param receiptTotal    기준일까지의 수금 합계
 * @param outstanding     잔액 = 판매 합계 - 수금 합계. 0 보다 크면 미수금, 작으면 선수금(미리 받은 돈)
 * @param lastReceiptDate 기준일까지의 최근 수금일 (수금이 없으면 null)
 */
public record ReceivableResponse(
        long customerId,
        String customerCode,
        String salonName,
        CustomerStatus status,
        BigDecimal salesTotal,
        BigDecimal receiptTotal,
        BigDecimal outstanding,
        LocalDate lastReceiptDate) {
}
