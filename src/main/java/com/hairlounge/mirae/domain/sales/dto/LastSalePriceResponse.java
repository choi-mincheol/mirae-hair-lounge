package com.hairlounge.mirae.domain.sales.dto;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * 거래처에 그 옵션을 마지막으로 판 단가 (T09-07 — 판매 등록 화면의 "지난번 n원" 표시, 설계: docs/menus/M05-sales.md 4.6).
 *
 * <p>확정된 판매만 기준으로 한다 (임시 저장·취소 제외). 판매 시점 품목 스냅샷의 단가라 지금 판매가와 다를 수 있다.</p>
 *
 * @param skuId     옵션 ID
 * @param unitPrice 마지막 판매의 단가 (원, 부가세 포함)
 * @param orderDate 그 판매의 판매일
 * @param orderNo   그 판매의 판매번호
 */
public record LastSalePriceResponse(long skuId, BigDecimal unitPrice, LocalDate orderDate, String orderNo) {
}
