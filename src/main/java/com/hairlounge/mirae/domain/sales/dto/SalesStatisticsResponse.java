package com.hairlounge.mirae.domain.sales.dto;

import java.math.BigDecimal;

/**
 * 매출 통계 한 줄 — T07-01 (설계: docs/menus/M07-dashboard.md 3장). Mapper 가 바로 매핑한다.
 *
 * <p>확정 판매만 센다 (임시 저장·취소 제외). 금액은 부가세 포함 판매 금액(원).</p>
 *
 * @param key    묶음 키 — 일별 {@code 2026-12-08}, 상품별 상품코드, 거래처별 거래처 코드
 * @param label  표시 이름 — 일별 null, 상품별 상품명, 거래처별 상호
 * @param amount 매출 합계 (없으면 0)
 * @param count  판매 건수 — 그 날·그 상품이 들어간·그 거래처의 확정 판매 수
 */
public record SalesStatisticsResponse(String key, String label, BigDecimal amount, long count) {
}
