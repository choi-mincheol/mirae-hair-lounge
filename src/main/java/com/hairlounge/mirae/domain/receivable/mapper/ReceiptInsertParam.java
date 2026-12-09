package com.hairlounge.mirae.domain.receivable.mapper;

import com.hairlounge.mirae.domain.receivable.domain.ReceiptMethod;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;

/**
 * 수금 등록 값 (T09-01 — F-RCV-02). 등록 후 MyBatis 가 생성된 {@code receiptId} 를 채운다 (그래서 record 가 아닌 클래스).
 */
public class ReceiptInsertParam {

    private Long receiptId;
    private final long customerId;
    private final LocalDate receiptDate;
    private final BigDecimal amount;
    private final ReceiptMethod method;
    private final String memo;
    private final OffsetDateTime createdAt;
    private final long createdBy;

    public ReceiptInsertParam(long customerId, LocalDate receiptDate, BigDecimal amount, ReceiptMethod method, String memo,
                              OffsetDateTime createdAt, long createdBy) {
        this.customerId = customerId;
        this.receiptDate = receiptDate;
        this.amount = amount;
        this.method = method;
        this.memo = memo;
        this.createdAt = createdAt;
        this.createdBy = createdBy;
    }

    public Long getReceiptId() {
        return receiptId;
    }

    /** MyBatis 가 생성된 키를 넣는다 */
    public void setReceiptId(Long receiptId) {
        this.receiptId = receiptId;
    }

    public long getCustomerId() {
        return customerId;
    }

    public LocalDate getReceiptDate() {
        return receiptDate;
    }

    public BigDecimal getAmount() {
        return amount;
    }

    public ReceiptMethod getMethod() {
        return method;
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
