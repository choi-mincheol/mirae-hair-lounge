package com.hairlounge.mirae.domain.receivable.domain;

import com.hairlounge.mirae.global.common.SortColumn;

/**
 * 미수금 현황 정렬 허용 컬럼 (화이트리스트). (T09-01 — 실제 식은 ReceivableMapper.xml 의 {@code <choose>} 에서만 정한다)
 */
public enum ReceivableSortColumn implements SortColumn {
    /** 미수금 (확정 판매 합계 - 수금 합계) */
    OUTSTANDING("outstanding"),
    /** 확정 판매 합계 */
    SALES_TOTAL("salesTotal"),
    /** 최근 수금일 */
    LAST_RECEIPT_DATE("lastReceiptDate"),
    /** 상호 */
    SALON_NAME("salonName");

    private final String property;

    ReceivableSortColumn(String property) {
        this.property = property;
    }

    @Override
    public String property() {
        return property;
    }
}
