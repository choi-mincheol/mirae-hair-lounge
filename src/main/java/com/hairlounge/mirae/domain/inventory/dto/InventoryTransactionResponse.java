package com.hairlounge.mirae.domain.inventory.dto;

import com.hairlounge.mirae.domain.inventory.domain.InventoryTxnType;

/**
 * 입고·조정 등록 결과 (T05-02). 화면은 이 응답의 변동 후 재고로 그 옵션 행만 바꿀 수 있다.
 *
 * @param txnId         만든 이력 ID
 * @param skuId         옵션 ID
 * @param txnType       유형
 * @param quantity      변동 수량
 * @param quantityAfter 변동 후 현재고
 */
public record InventoryTransactionResponse(long txnId, long skuId, InventoryTxnType txnType, int quantity, int quantityAfter) {
}
