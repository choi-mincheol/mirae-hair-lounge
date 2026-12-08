package com.hairlounge.mirae.domain.sales.mapper;

import java.math.BigDecimal;

/**
 * 판매 목록 조건 전체의 합계 (T06-02 — F-SAL-02 "합계 금액 표시"). 페이지와 무관하게 조건에 맞는 모든 판매를 더한다.
 *
 * @param confirmedTotal 확정 판매 합계 (매출, 부가세 포함)
 * @param draftTotal     임시 저장 합계 (아직 출고 전)
 */
public record SalesOrderTotals(BigDecimal confirmedTotal, BigDecimal draftTotal) {
}
