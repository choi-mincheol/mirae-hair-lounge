package com.hairlounge.mirae.domain.sales.domain;

import com.hairlounge.mirae.global.common.SortColumn;

/**
 * 판매 목록 정렬 허용 컬럼 (화이트리스트). (T06-02 — 실제 컬럼명은 SalesOrderMapper.xml 의 {@code <choose>} 에서만 정한다)
 */
public enum SalesOrderSortColumn implements SortColumn {
    ORDER_DATE("orderDate"),
    ORDER_NO("orderNo"),
    TOTAL_AMOUNT("totalAmount");

    private final String property;

    SalesOrderSortColumn(String property) {
        this.property = property;
    }

    @Override
    public String property() {
        return property;
    }
}
