package com.hairlounge.mirae.domain.customer.domain;

/**
 * 거래처 거래 상태. (T04-01 — DB {@code customer.status} 의 CHECK 제약 {@code ck_customer_status} 와 이름이 같아야 한다)
 */
public enum CustomerStatus {
    /** 거래중 */
    ACTIVE,
    /** 비활성 — 판매 등록 자동완성에서 빠진다 (F-CUS-04) */
    INACTIVE
}
