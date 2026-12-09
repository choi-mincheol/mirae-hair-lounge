package com.hairlounge.mirae.domain.receivable.dto;

import com.hairlounge.mirae.domain.receivable.domain.ReceiptMethod;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;

/**
 * 수금 한 건 (T09-01 — 내역 목록 한 줄·상세·등록 응답). Mapper 가 바로 매핑한다. 삭제된 수금은 응답하지 않는다.
 *
 * @param memo          메모 (금융정보 입력 금지 — 화면이 안내)
 * @param createdByName 등록자 이름
 */
public record ReceiptResponse(
        long receiptId,
        long customerId,
        String customerCode,
        String salonName,
        LocalDate receiptDate,
        BigDecimal amount,
        ReceiptMethod method,
        String memo,
        String createdByName,
        OffsetDateTime createdAt) {
}
