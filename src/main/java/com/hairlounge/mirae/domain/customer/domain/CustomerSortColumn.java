package com.hairlounge.mirae.domain.customer.domain;

import com.hairlounge.mirae.global.common.SortColumn;

/**
 * 거래처 목록 정렬 허용 컬럼 (화이트리스트). (T04-01 — 실제 컬럼명은 CustomerMapper.xml 의 {@code <choose>} 에서만 정한다)
 */
public enum CustomerSortColumn implements SortColumn {
    CUSTOMER_CODE("customerCode"),
    SALON_NAME("salonName"),
    CREATED_AT("createdAt");

    private final String property;

    CustomerSortColumn(String property) {
        this.property = property;
    }

    @Override
    public String property() {
        return property;
    }
}
