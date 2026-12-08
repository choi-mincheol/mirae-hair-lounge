package com.hairlounge.mirae.domain.sales.domain;

/**
 * 판매 상태. (T06-01, DB CHECK {@code ck_sales_order_status} 와 이름이 같아야 한다 — {@code SalesSchemaTest} 가 확인)
 *
 * <p>전이: DRAFT → CONFIRMED → CANCELED. DRAFT 만 수정·삭제(T06-02), 확정·취소는 T06-03.</p>
 */
public enum SalesOrderStatus {
    /** 임시 저장 — 재고에 영향 없음, 수정·삭제 가능 */
    DRAFT,
    /** 확정 — 재고 차감 (출고) */
    CONFIRMED,
    /** 취소 — 확정 건만, 재고 복원·사유 필수 */
    CANCELED
}
