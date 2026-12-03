package com.hairlounge.mirae.domain.inventory.mapper;

/**
 * 잠근 재고 행의 수량 (T05-01) — 삭제 전 재고 확인 등 "잠근 뒤 판단" 에 쓴다.
 *
 * @param skuId    옵션 ID
 * @param skuCode  옵션 코드 (오류 문구용)
 * @param quantity 현재고
 */
public record InventoryStock(long skuId, String skuCode, int quantity) {
}
