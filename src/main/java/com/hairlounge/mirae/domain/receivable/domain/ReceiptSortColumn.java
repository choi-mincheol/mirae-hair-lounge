package com.hairlounge.mirae.domain.receivable.domain;

import com.hairlounge.mirae.global.common.SortColumn;

/**
 * 수금 내역 정렬 허용 컬럼 (화이트리스트). (T09-01 — 실제 컬럼명은 ReceiptMapper.xml 의 {@code <choose>} 에서만 정한다)
 */
public enum ReceiptSortColumn implements SortColumn {
    RECEIPT_DATE("receiptDate"),
    AMOUNT("amount");

    private final String property;

    ReceiptSortColumn(String property) {
        this.property = property;
    }

    @Override
    public String property() {
        return property;
    }
}
