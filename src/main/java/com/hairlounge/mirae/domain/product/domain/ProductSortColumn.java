package com.hairlounge.mirae.domain.product.domain;

import com.hairlounge.mirae.global.common.SortColumn;

/**
 * 상품 목록 정렬 허용 컬럼 (화이트리스트). (T03-02 — 실제 컬럼명은 ProductMapper.xml 의 {@code <choose>} 에서만 정한다)
 */
public enum ProductSortColumn implements SortColumn {
    PRODUCT_CODE("productCode"),
    PRODUCT_NAME("productName"),
    CREATED_AT("createdAt");

    private final String property;

    ProductSortColumn(String property) {
        this.property = property;
    }

    @Override
    public String property() {
        return property;
    }
}
