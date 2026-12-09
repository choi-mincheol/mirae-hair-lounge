package com.hairlounge.mirae.domain.receivable.dto;

import com.hairlounge.mirae.global.common.PageResponse;

import java.math.BigDecimal;
import java.util.List;

/**
 * 수금 내역 응답 (T09-01 — F-RCV-03) — 공통 페이지 응답 5개 필드 + 조건 전체 수금 합계.
 *
 * <pre>{ "content": [...], "page": 0, "size": 20, "totalElements": 35, "totalPages": 2, "amountTotal": 830000 }</pre>
 *
 * @param amountTotal 조건에 맞는 수금 합계 (페이지와 무관, 삭제된 수금 제외)
 */
public record ReceiptPageResponse(
        List<ReceiptResponse> content,
        int page,
        int size,
        long totalElements,
        int totalPages,
        BigDecimal amountTotal) {

    public ReceiptPageResponse {
        content = List.copyOf(content);
    }

    public static ReceiptPageResponse of(PageResponse<ReceiptResponse> page, BigDecimal amountTotal) {
        return new ReceiptPageResponse(page.content(), page.page(), page.size(), page.totalElements(), page.totalPages(),
                amountTotal);
    }
}
