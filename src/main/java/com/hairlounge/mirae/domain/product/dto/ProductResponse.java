package com.hairlounge.mirae.domain.product.dto;

import com.hairlounge.mirae.domain.product.domain.ProductUnit;
import com.hairlounge.mirae.domain.product.mapper.ProductRow;

import java.time.OffsetDateTime;
import java.util.List;

/**
 * 상품 응답 — 목록 항목과 상세에 같이 쓴다 (상품 공통 정보 + 삭제되지 않은 옵션 목록). (T03-02, F-PRD-03·04)
 *
 * <p>목록 화면은 상품 단위로 묶어 보여 주고 펼치면 옵션이 보이므로, 목록에도 옵션을 담는다.
 * 판매가 범위·옵션 수는 화면에서 {@code skus} 로 계산한다.</p>
 */
public record ProductResponse(
        long productId,
        String productCode,
        long categoryId,
        String categoryCode,
        String categoryName,
        String productName,
        String brand,
        String spec,
        ProductUnit unit,
        String memo,
        OffsetDateTime createdAt,
        OffsetDateTime updatedAt,
        List<SkuResponse> skus) {

    public static ProductResponse of(ProductRow row, List<SkuResponse> skus) {
        return new ProductResponse(row.productId(), row.productCode(), row.categoryId(), row.categoryCode(),
                row.categoryName(), row.productName(), row.brand(), row.spec(), row.unit(), row.memo(),
                row.createdAt(), row.updatedAt(), List.copyOf(skus));
    }
}
