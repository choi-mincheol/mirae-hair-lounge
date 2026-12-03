package com.hairlounge.mirae.domain.inventory.mapper;

import com.hairlounge.mirae.domain.inventory.domain.InventoryTxnType;

import java.time.OffsetDateTime;

/**
 * 재고 이력 검색 조건 (T05-03 — F-INV-04). 서비스가 정리한 값만 담는다.
 *
 * @param keywordPattern 상품명·상품코드·옵션명·옵션 코드 부분 일치 패턴 (LIKE 이스케이프 완료, 없으면 null)
 * @param skuId          옵션 하나만
 * @param txnType        유형 하나만
 * @param fromInclusive  이 시각 이후 (포함) — 시작일 00:00 (한국 시간)
 * @param toExclusive    이 시각 전 (미포함) — 종료일 다음 날 00:00 (한국 시간)
 */
public record InventoryTransactionSearchCondition(String keywordPattern, Long skuId, InventoryTxnType txnType,
                                                  OffsetDateTime fromInclusive, OffsetDateTime toExclusive) {
}
