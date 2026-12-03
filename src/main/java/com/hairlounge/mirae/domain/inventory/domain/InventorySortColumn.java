package com.hairlounge.mirae.domain.inventory.domain;

import com.hairlounge.mirae.global.common.SortColumn;

/**
 * 재고 현황 목록 정렬 허용 컬럼 (화이트리스트 — {@code sort} 파라미터 값). XML 에서 {@code <choose>} 로 실제 컬럼으로 바꾼다. (T05-01)
 */
public enum InventorySortColumn implements SortColumn {
    /** 옵션 코드 (기본) */
    SKU_CODE("skuCode"),
    /** 상품명 → 옵션 순서 */
    PRODUCT_NAME("productName"),
    /** 현재고 */
    QUANTITY("quantity");

    private final String property;

    InventorySortColumn(String property) {
        this.property = property;
    }

    @Override
    public String property() {
        return property;
    }
}
