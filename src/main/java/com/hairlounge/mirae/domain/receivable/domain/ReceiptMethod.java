package com.hairlounge.mirae.domain.receivable.domain;

/**
 * 수금 방법 (T09-01 — F-RCV-02, DB CHECK {@code ck_receipt_method} 와 같은 값).
 *
 * <p>방법 구분만 기록한다. 계좌번호·카드번호 등 금융정보는 저장하지 않는다 (docs/menus/M08-receivable.md 4장).</p>
 */
public enum ReceiptMethod {
    /** 현금 */
    CASH,
    /** 계좌이체 */
    TRANSFER,
    /** 카드 */
    CARD,
    /** 기타 (어음·상계 등) */
    ETC
}
