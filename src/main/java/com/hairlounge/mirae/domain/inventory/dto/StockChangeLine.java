package com.hairlounge.mirae.domain.inventory.dto;

/**
 * 판매 확정·취소로 바뀌는 재고 한 줄 (T06-03 — 판매 도메인이 {@code InventoryCommandService.saleOut/saleCancelIn} 에 넘긴다).
 *
 * <p>재고 부족 오류를 호출한 쪽의 입력 위치로 알려 주려고 오류 필드 이름과 표시 이름을 함께 받는다
 * (재고 도메인은 판매 품목의 줄 번호를 모른다).</p>
 *
 * @param skuId      옵션 ID
 * @param quantity   줄일(또는 늘릴) 수량 1~99,999
 * @param errorField 부족할 때 {@code errors[].field} 에 쓸 이름 (예: {@code items[0].quantity})
 * @param label      부족할 때 문구에 쓸 이름 (예: "OO 염모제 6N")
 */
public record StockChangeLine(long skuId, int quantity, String errorField, String label) {
}
