package com.hairlounge.mirae.domain.sales.mapper;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;

/**
 * 판매 등록 파라미터 (T06-01). INSERT 후 MyBatis 가 생성된 {@code orderId} 를 채운다 ({@code useGeneratedKeys}).
 * 상태는 DB 기본값 DRAFT.
 */
public class SalesOrderInsertParam {

    private Long orderId;
    private final String orderNo;
    private final long customerId;
    private final LocalDate orderDate;
    private final BigDecimal totalAmount;
    private final BigDecimal supplyAmount;
    private final BigDecimal vatAmount;
    private final String memo;
    private final OffsetDateTime createdAt;
    private final long createdBy;

    public SalesOrderInsertParam(String orderNo, long customerId, LocalDate orderDate, BigDecimal totalAmount,
                                 BigDecimal supplyAmount, BigDecimal vatAmount, String memo, OffsetDateTime createdAt,
                                 long createdBy) {
        this.orderNo = orderNo;
        this.customerId = customerId;
        this.orderDate = orderDate;
        this.totalAmount = totalAmount;
        this.supplyAmount = supplyAmount;
        this.vatAmount = vatAmount;
        this.memo = memo;
        this.createdAt = createdAt;
        this.createdBy = createdBy;
    }

    public Long getOrderId() {
        return orderId;
    }

    /** MyBatis 가 생성된 키를 넣는다 */
    public void setOrderId(Long orderId) {
        this.orderId = orderId;
    }

    public String getOrderNo() {
        return orderNo;
    }

    public long getCustomerId() {
        return customerId;
    }

    public LocalDate getOrderDate() {
        return orderDate;
    }

    public BigDecimal getTotalAmount() {
        return totalAmount;
    }

    public BigDecimal getSupplyAmount() {
        return supplyAmount;
    }

    public BigDecimal getVatAmount() {
        return vatAmount;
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
