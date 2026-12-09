package com.hairlounge.mirae.global.audit;

/**
 * 감사 로그 대상 종류 — DB {@code ck_audit_log_target_type} CHECK 와 같은 이름 (T08-01, 명세: docs/tables/audit_log.md).
 * 값을 더하면 마이그레이션의 CHECK 도 함께 바꾼다 ({@code AuditLogMapperTest} 가 일치를 확인).
 */
public enum AuditTargetType {
    USER,
    CUSTOMER,
    SALES_ORDER,
    PRODUCT_CATEGORY,
    PRODUCT,
    PRODUCT_SKU,
    /** 재고 — 대상 ID 는 옵션 ID (T08-01b) */
    INVENTORY,
    AUDIT_LOG,
    LOGIN_HISTORY,
    /** 수금 (T09-01 — V8 에서 CHECK 추가) */
    RECEIPT
}
