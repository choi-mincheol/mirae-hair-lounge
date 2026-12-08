package com.hairlounge.mirae.domain.sales.dto;

import com.hairlounge.mirae.domain.sales.mapper.SalesOrderItemValues;

import java.math.BigDecimal;

/**
 * 판매 품목 응답 (T06-01). 상품 정보는 판매 시점 스냅샷이다.
 *
 * @param basePrice 기준가(옵션 판매가) — {@code unitPrice} 와 다르면 단가를 직접 바꾼 것
 */
public record SalesOrderItemResponse(
        int lineNo,
        long skuId,
        String skuCode,
        String productName,
        String optionName,
        String spec,
        String unit,
        int quantity,
        BigDecimal basePrice,
        BigDecimal unitPrice,
        BigDecimal amount) {

    public static SalesOrderItemResponse of(SalesOrderItemValues v) {
        return new SalesOrderItemResponse(v.lineNo(), v.skuId(), v.skuCode(), v.productName(), v.optionName(), v.spec(),
                v.unit(), v.quantity(), v.basePrice(), v.unitPrice(), v.amount());
    }
}
