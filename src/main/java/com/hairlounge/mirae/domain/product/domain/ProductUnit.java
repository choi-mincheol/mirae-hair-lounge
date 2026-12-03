package com.hairlounge.mirae.domain.product.domain;

/**
 * 상품 단위. (T03-02, DB {@code product.unit} CHECK 제약과 같은 값 — docs/tables/product.md)
 *
 * <p>화면 표시 이름(개·병·박스·세트)은 화면 JS 가 정한다.</p>
 */
public enum ProductUnit {
    /** 개 */
    EA,
    /** 병 */
    BOTTLE,
    /** 박스 */
    BOX,
    /** 세트 */
    SET
}
