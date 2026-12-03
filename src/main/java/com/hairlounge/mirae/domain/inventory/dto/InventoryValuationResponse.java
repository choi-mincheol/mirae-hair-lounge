package com.hairlounge.mirae.domain.inventory.dto;

import java.math.BigDecimal;

/**
 * 재고 금액 (매입가 기준, 관리자 전용) — T05-04 (설계: docs/menus/M06-inventory.md 2장, 2026-12-03 승인 ②).
 *
 * <p>매입가를 다루는 값이라 일반 사용자도 보는 재고 현황 응답에는 넣지 않고 이 응답으로만 준다.</p>
 *
 * @param totalValue      삭제되지 않은 옵션의 현재고 × 매입가 합계 (원, 판매중지 옵션 포함)
 * @param stockedSkuCount 재고가 1개 이상인 옵션 수
 */
public record InventoryValuationResponse(BigDecimal totalValue, long stockedSkuCount) {
}
