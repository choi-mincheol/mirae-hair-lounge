package com.hairlounge.mirae.domain.sales.mapper;

import java.math.BigDecimal;

/**
 * 판매 품목 한 줄 — 서버가 계산·정리한 저장 값 (T06-01). 등록 SQL 과 등록 응답이 함께 쓴다.
 *
 * @param lineNo      행 번호 1~100 (같은 옵션을 합친 뒤 순서대로 다시 매김)
 * @param skuId       옵션 ID
 * @param skuCode     판매 시점 옵션 코드
 * @param productName 판매 시점 상품명
 * @param optionName  판매 시점 옵션명 (기본 옵션이면 null)
 * @param spec        판매 시점 규격
 * @param unit        판매 시점 단위 (EA·BOTTLE·BOX·SET — enum 이름 그대로 저장)
 * @param quantity    수량 (같은 옵션 줄은 합산)
 * @param basePrice   기준가 = 옵션 판매가
 * @param unitPrice   실제 단가 (입력이 없으면 기준가)
 * @param amount      금액 = 수량 × 단가
 */
public record SalesOrderItemValues(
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

    /** 단가를 기준가와 다르게 직접 입력했는가 (감사 기록 대상) */
    public boolean priceChanged() {
        return unitPrice.compareTo(basePrice) != 0;
    }
}
