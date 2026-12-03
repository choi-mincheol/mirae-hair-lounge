package com.hairlounge.mirae.domain.inventory.domain;

/**
 * 재고 조정 사유 — DB {@code inventory_transaction.reason_code} CHECK 와 같은 이름. 조정(ADJUST_IN·ADJUST_OUT)이면 필수. (T05-01)
 */
public enum InventoryReasonCode {
    /** 파손 */
    DAMAGED,
    /** 분실 */
    LOST,
    /** 유통기한 폐기 */
    EXPIRED,
    /** 실사(재고 조사) 결과 */
    STOCKTAKE,
    /** 샘플 증정 */
    SAMPLE,
    /** 기타 (메모에 내용) */
    ETC
}
