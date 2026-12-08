package com.hairlounge.mirae.domain.sales.domain;

/**
 * 문서번호 종류. (T06-01, DB CHECK {@code ck_doc_sequence_seq_type} 와 이름이 같아야 한다 — {@code SalesSchemaTest} 가 확인)
 *
 * <p>종류마다 일자별로 1부터 번호를 매긴다 ({@code doc_sequence}). 수금(T09-01) 등을 추가하면 CHECK 도 함께 바꾼다.</p>
 */
public enum DocSequenceType {
    /** 판매번호 SO-yyyyMMdd-0001 (판매일 기준) */
    SALES_ORDER
}
