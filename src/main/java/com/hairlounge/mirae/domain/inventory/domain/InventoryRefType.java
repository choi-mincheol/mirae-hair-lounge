package com.hairlounge.mirae.domain.inventory.domain;

/**
 * 재고 변동의 발생 출처 — DB {@code inventory_transaction.ref_type} CHECK 와 같은 이름. (T05-01)
 */
public enum InventoryRefType {
    /** 판매 건 (판매 출고·판매 취소 입고, ref_id = 판매 ID 필수) */
    SALES_ORDER,
    /** 사람이 직접 입력 (입고·조정) */
    MANUAL
}
