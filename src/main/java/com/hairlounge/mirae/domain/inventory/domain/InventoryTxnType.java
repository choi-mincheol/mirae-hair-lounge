package com.hairlounge.mirae.domain.inventory.domain;

/**
 * 재고 변동 유형 — DB {@code inventory_transaction.txn_type} CHECK 와 같은 이름. (T05-01, 설계: docs/menus/M06-inventory.md 1장)
 *
 * <p>이력의 수량은 항상 양수이고, 재고를 늘리는지 줄이는지는 유형으로 정한다({@link #increases()}).
 * 사람이 직접 등록할 수 있는 유형은 입고·조정뿐이다({@link #isManual()}) — 판매 출고·취소는 판매 기능만 만든다.
 * 조정({@link #isAdjustment()})은 관리자만, 사유 필수 (T05-02).</p>
 */
public enum InventoryTxnType {
    /** 입고 — 매입처에서 물건을 받음 (+) */
    INBOUND(true, true, false),
    /** 판매 출고 — 판매 확정 (−), 판매 기능만 만든다 */
    SALE_OUT(false, false, false),
    /** 판매 취소 입고 — 확정된 판매 취소 (+), 판매 기능만 만든다 */
    SALE_CANCEL_IN(true, false, false),
    /** 조정 증가 — 실사 결과 더 많음 (+), 사유 필수 */
    ADJUST_IN(true, true, true),
    /** 조정 감소 — 파손·분실·폐기·샘플 (−), 사유 필수 */
    ADJUST_OUT(false, true, true);

    private final boolean increases;
    private final boolean manual;
    private final boolean adjustment;

    InventoryTxnType(boolean increases, boolean manual, boolean adjustment) {
        this.increases = increases;
        this.manual = manual;
        this.adjustment = adjustment;
    }

    /** 재고를 늘리는 유형인가 */
    public boolean increases() {
        return increases;
    }

    /** 사람이 직접 등록할 수 있는 유형인가 (입고·조정 — 출처 MANUAL) */
    public boolean isManual() {
        return manual;
    }

    /** 조정(증가·감소)인가 — 관리자만, 사유 필수 */
    public boolean isAdjustment() {
        return adjustment;
    }
}
