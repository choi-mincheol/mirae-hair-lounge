package com.hairlounge.mirae.domain.product.mapper;

import com.hairlounge.mirae.domain.product.domain.SkuStatus;

import java.math.BigDecimal;

/**
 * 옵션 조회 행. 여러 상품의 옵션을 한 번에 읽어 {@code productId} 로 묶는다. (T03-02)
 *
 * <p>매입가를 포함하므로 응답으로 그대로 내보내지 않고 {@code SkuResponse.of(row, 매입가 표시 여부)} 로 바꾼다.</p>
 */
public record ProductSkuRow(
        long skuId,
        long productId,
        String skuCode,
        String optionName,
        BigDecimal purchasePrice,
        BigDecimal salePrice,
        int safetyStock,
        SkuStatus status,
        int sortOrder) {
}
