package com.hairlounge.mirae.domain.inventory.mapper;

/**
 * 재고 현황 검색 조건 (T05-01, F-INV-01).
 *
 * @param keywordPattern LIKE 이스케이프된 검색어 (상품명·상품코드·옵션명·옵션 코드), 없으면 null
 * @param categoryId     카테고리, 없으면 null
 * @param belowSafety    true 면 현재고가 안전재고보다 적은 옵션만
 */
public record InventorySearchCondition(String keywordPattern, Long categoryId, boolean belowSafety) {
}
