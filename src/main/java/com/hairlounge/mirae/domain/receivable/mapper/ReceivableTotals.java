package com.hairlounge.mirae.domain.receivable.mapper;

import java.math.BigDecimal;

/**
 * 미수금 현황 조건 전체 합계 (T09-01 — 페이지와 무관하게 조건에 맞는 모든 거래처를 더한다).
 *
 * @param salesTotal       확정 판매 합계
 * @param receiptTotal     수금 합계
 * @param outstandingTotal 잔액 합계 (= 판매 합계 - 수금 합계, 선수금이 있으면 그만큼 줄어든다)
 */
public record ReceivableTotals(BigDecimal salesTotal, BigDecimal receiptTotal, BigDecimal outstandingTotal) {
}
