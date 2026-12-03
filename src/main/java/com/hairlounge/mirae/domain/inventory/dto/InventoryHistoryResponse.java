package com.hairlounge.mirae.domain.inventory.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.hairlounge.mirae.domain.inventory.domain.InventoryReasonCode;
import com.hairlounge.mirae.domain.inventory.domain.InventoryRefType;
import com.hairlounge.mirae.domain.inventory.domain.InventoryTxnType;

import java.time.OffsetDateTime;

/**
 * 재고 이력 한 줄 (T05-03 — F-INV-04). Mapper 가 생성자 인자 이름 = 칼럼 별칭으로 바로 매핑한다.
 *
 * <p>삭제된 옵션·상품의 이력도 보여 준다 (원장) — {@code skuDeleted} 로 구분한다. 매입가는 담지 않는다.</p>
 *
 * @param txnId         이력 ID
 * @param createdAt     발생 일시
 * @param skuId         옵션 ID
 * @param skuCode       옵션 코드
 * @param productId     상품 ID
 * @param productCode   상품 코드
 * @param productName   상품명
 * @param optionName    옵션명
 * @param skuDeleted    옵션 또는 상품이 삭제됨
 * @param txnType       유형
 * @param quantity      변동 수량 (항상 양수)
 * @param quantityAfter 변동 후 현재고
 * @param refType       출처 (판매 / 직접 입력)
 * @param refId         판매 건 ID (판매면 — 주문번호 링크는 판매 기능 T06 이후)
 * @param reasonCode    조정 사유
 * @param supplierName  매입처명
 * @param memo          메모
 * @param createdBy     처리자 ID
 * @param createdByName 처리자 이름
 */
public record InventoryHistoryResponse(long txnId, OffsetDateTime createdAt, long skuId, String skuCode, long productId,
                                       String productCode, String productName, String optionName, boolean skuDeleted,
                                       InventoryTxnType txnType, int quantity, int quantityAfter, InventoryRefType refType,
                                       Long refId, InventoryReasonCode reasonCode, String supplierName, String memo,
                                       Long createdBy, String createdByName) {

    /** 증감 부호를 붙인 수량 (입고·증가 +, 출고·감소 −) — 방향은 유형 enum 한 곳에서 정한다 */
    @JsonProperty("signedQuantity")
    public int signedQuantity() {
        return txnType.increases() ? quantity : -quantity;
    }
}
