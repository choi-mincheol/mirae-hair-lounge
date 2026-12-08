package com.hairlounge.mirae.domain.sales.mapper;

import com.hairlounge.mirae.domain.sales.domain.SalesOrderStatus;

import java.time.LocalDate;

/**
 * 판매 목록 검색 조건 (T06-02). null 인 항목은 조건에서 빠진다.
 *
 * @param keywordPattern 판매번호·상호·거래처 코드 부분 일치 — LIKE 이스케이프 완료 값 ({@code LikePattern.escape})
 * @param customerId     거래처 하나만
 * @param status         상태 하나만
 * @param fromDate       판매일 시작 (포함)
 * @param toDate         판매일 끝 (포함) — 판매일은 DATE 라 시간대 변환 없이 그대로 비교한다
 */
public record SalesOrderSearchCondition(String keywordPattern, Long customerId, SalesOrderStatus status,
                                        LocalDate fromDate, LocalDate toDate) {
}
