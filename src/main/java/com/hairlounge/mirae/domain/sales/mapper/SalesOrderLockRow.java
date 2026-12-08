package com.hairlounge.mirae.domain.sales.mapper;

import com.hairlounge.mirae.domain.sales.domain.SalesOrderStatus;

/**
 * 잠근 판매 행의 상태 판단용 값 (T06-02 수정·삭제, T06-03 확정·취소 — {@code SalesOrderMapper#lockById}).
 *
 * @param orderNo    판매번호 (재고 이력 메모·로그)
 * @param status     잠근 뒤 읽은 최신 상태
 * @param customerId 거래처 (확정 때 비활성 여부 재검사)
 * @param createdBy  등록자 (일반 사용자의 취소 권한 — 본인 등록 건만). 없을 수 있다
 */
public record SalesOrderLockRow(long orderId, String orderNo, SalesOrderStatus status, long customerId, Long createdBy) {
}
