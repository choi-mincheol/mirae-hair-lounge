package com.hairlounge.mirae.domain.receivable.mapper;

import java.time.LocalDate;

/**
 * 미수금 현황 검색 조건 (T09-01 — F-RCV-01).
 *
 * @param asOf            기준일 — 판매일·수금일이 이 날짜 이하인 것만 더한다 (취소 판매·삭제 수금은 날짜와 상관없이 뺀다)
 * @param keywordPattern  상호·거래처 코드 부분 일치 — LIKE 이스케이프 완료 값, null 이면 조건 없음
 * @param onlyOutstanding true 면 잔액(미수금 또는 선수금)이 0 이 아닌 거래처만
 */
public record ReceivableSearchCondition(LocalDate asOf, String keywordPattern, boolean onlyOutstanding) {
}
