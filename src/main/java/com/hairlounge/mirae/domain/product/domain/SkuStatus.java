package com.hairlounge.mirae.domain.product.domain;

/**
 * 옵션(재고 단위) 판매 상태. (T03-02, DB {@code product_sku.status} CHECK 제약과 같은 값)
 *
 * <p>상품 목록의 상태 필터에도 쓴다: {@code ON_SALE} = 판매중 옵션이 하나라도 있는 상품, {@code STOPPED} = 모든 옵션이 중지된 상품.</p>
 */
public enum SkuStatus {
    /** 판매중 */
    ON_SALE,
    /** 판매중지 — 판매 등록 자동완성에서 빠진다 */
    STOPPED
}
