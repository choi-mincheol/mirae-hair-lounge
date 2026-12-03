package com.hairlounge.mirae.domain.inventory.mapper;

import com.hairlounge.mirae.domain.inventory.domain.InventoryReasonCode;
import com.hairlounge.mirae.domain.inventory.domain.InventoryRefType;
import com.hairlounge.mirae.domain.inventory.domain.InventoryTxnType;

import java.time.OffsetDateTime;

/**
 * 재고 이력 등록 파라미터 (T05-02). INSERT 후 MyBatis 가 생성된 {@code txnId} 를 채운다 ({@code useGeneratedKeys}).
 */
public class InventoryTransactionInsertParam {

    private Long txnId;
    private final long skuId;
    private final InventoryTxnType txnType;
    private final int quantity;
    private final int quantityAfter;
    private final InventoryRefType refType;
    private final Long refId;
    private final InventoryReasonCode reasonCode;
    private final String supplierName;
    private final String memo;
    private final OffsetDateTime createdAt;
    private final long createdBy;

    public InventoryTransactionInsertParam(long skuId, InventoryTxnType txnType, int quantity, int quantityAfter,
                                           InventoryRefType refType, Long refId, InventoryReasonCode reasonCode,
                                           String supplierName, String memo, OffsetDateTime createdAt, long createdBy) {
        this.skuId = skuId;
        this.txnType = txnType;
        this.quantity = quantity;
        this.quantityAfter = quantityAfter;
        this.refType = refType;
        this.refId = refId;
        this.reasonCode = reasonCode;
        this.supplierName = supplierName;
        this.memo = memo;
        this.createdAt = createdAt;
        this.createdBy = createdBy;
    }

    public Long getTxnId() {
        return txnId;
    }

    /** MyBatis 가 생성된 키를 넣는다 */
    public void setTxnId(Long txnId) {
        this.txnId = txnId;
    }

    public long getSkuId() {
        return skuId;
    }

    public InventoryTxnType getTxnType() {
        return txnType;
    }

    public int getQuantity() {
        return quantity;
    }

    public int getQuantityAfter() {
        return quantityAfter;
    }

    public InventoryRefType getRefType() {
        return refType;
    }

    public Long getRefId() {
        return refId;
    }

    public InventoryReasonCode getReasonCode() {
        return reasonCode;
    }

    public String getSupplierName() {
        return supplierName;
    }

    public String getMemo() {
        return memo;
    }

    public OffsetDateTime getCreatedAt() {
        return createdAt;
    }

    public long getCreatedBy() {
        return createdBy;
    }
}
