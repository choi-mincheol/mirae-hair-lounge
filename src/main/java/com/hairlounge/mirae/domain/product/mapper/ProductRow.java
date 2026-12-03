package com.hairlounge.mirae.domain.product.mapper;

import com.hairlounge.mirae.domain.product.domain.ProductUnit;

import java.time.OffsetDateTime;

/**
 * 상품 조회 행 (상품 + 카테고리 코드·이름). 옵션은 {@link ProductSkuMapper} 로 따로 읽어 서비스에서 합친다. (T03-02)
 *
 * <p>내부 관리 칼럼(채번 번호·삭제 정보·등록자)은 담지 않는다.</p>
 */
public record ProductRow(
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
        OffsetDateTime updatedAt) {
}
