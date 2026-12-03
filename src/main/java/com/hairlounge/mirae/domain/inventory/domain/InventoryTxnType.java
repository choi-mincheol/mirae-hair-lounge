package com.hairlounge.mirae.domain.inventory.domain;

/**
 * 재고 변동 유형 — DB {@code inventory_transaction.txn_type} CHECK 와 같은 이름. (T05-01, 설계: docs/menus/M06-inventory.md 1장)
 *
 * <p>이력의 수량은 항상 양수이고, 재고를 늘리는지 줄이는지는 유형으로 정한다({@link #increases()}).</p>
 */
public enum InventoryTxnType {
    /** 입고 — 매입처에서 물건을 받음 (+) */
    INBOUND(true),
    /** 판매 출고 — 판매 확정 (−), 판매 기능만 만든다 */
    SALE_OUT(false),
    /** 판매 취소 입고 — 확정된 판매 취소 (+), 판매 기능만 만든다 */
    SALE_CANCEL_IN(true),
    /** 조정 증가 — 실사 결과 더 많음 (+), 사유 필수 */
    ADJUST_IN(true),
    /** 조정 감소 — 파손·분실·폐기·샘플 (−), 사유 필수 */
    ADJUST_OUT(false);

    private final boolean increases;

    InventoryTxnType(boolean increases) {
        this.increases = increases;
    }

    /** 재고를 늘리는 유형인가 */
    public boolean increases() {
        return increases;
    }
}
