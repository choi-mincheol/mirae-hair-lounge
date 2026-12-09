package com.hairlounge.mirae.domain.receivable.mapper;

import com.hairlounge.mirae.domain.receivable.domain.ReceiptMethod;

import java.time.LocalDate;

/**
 * 수금 내역 검색 조건 (T09-01 — F-RCV-03). null 인 항목은 조건에서 빠진다. 삭제된 수금은 항상 빠진다.
 *
 * @param keywordPattern 상호·거래처 코드 부분 일치 — LIKE 이스케이프 완료 값 ({@code LikePattern.escape})
 * @param customerId     거래처 하나만
 * @param method         수금 방법 하나만
 * @param fromDate       수금일 시작 (포함)
 * @param toDate         수금일 끝 (포함) — 수금일은 DATE 라 시간대 변환 없이 그대로 비교한다
 */
public record ReceiptSearchCondition(String keywordPattern, Long customerId, ReceiptMethod method,
                                     LocalDate fromDate, LocalDate toDate) {
}
