package com.hairlounge.mirae.domain.product.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.hairlounge.mirae.domain.product.domain.SkuStatus;
import com.hairlounge.mirae.domain.product.mapper.ProductSkuRow;

import java.math.BigDecimal;

/**
 * 옵션 응답 (상품 응답의 {@code skus[]}). (T03-02)
 *
 * <p><b>매입가는 관리자에게만</b> 보낸다 — 일반 사용자 응답에서는 필드 자체가 빠진다 (M03 화면 규칙, 시나리오 6).</p>
 *
 * @param optionName 옵션명 — null 이면 기본 옵션(옵션 없는 상품, 화면에서 숨김)
 */
public record SkuResponse(
        long skuId,
        String skuCode,
        String optionName,
        @JsonInclude(JsonInclude.Include.NON_NULL) BigDecimal purchasePrice,
        BigDecimal salePrice,
        int safetyStock,
        SkuStatus status,
        int sortOrder) {

    /**
     * 조회 행을 응답으로 바꾼다.
     *
     * @param showPurchasePrice false 면 매입가를 빼고 보낸다 (일반 사용자)
     */
    public static SkuResponse of(ProductSkuRow row, boolean showPurchasePrice) {
        return new SkuResponse(row.skuId(), row.skuCode(), row.optionName(),
                showPurchasePrice ? row.purchasePrice() : null,
                row.salePrice(), row.safetyStock(), row.status(), row.sortOrder());
    }
}
