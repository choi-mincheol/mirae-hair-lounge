package com.hairlounge.mirae.domain.receivable.dto;

import com.hairlounge.mirae.domain.receivable.mapper.ReceivableTotals;
import com.hairlounge.mirae.global.common.PageResponse;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * 미수금 현황 응답 (T09-01 — F-RCV-01) — 공통 페이지 응답 5개 필드 + 기준일 + 조건 전체 합계 3개.
 *
 * <pre>{ "content": [...], "page": 0, "size": 20, "totalElements": 12, "totalPages": 1, "asOf": "2026-12-09",
 *   "salesTotal": 1250000, "receiptTotal": 830000, "outstandingTotal": 420000 }</pre>
 *
 * @param asOf             실제로 적용한 기준일 (요청에 없으면 오늘)
 * @param salesTotal       조건 전체의 확정 판매 합계
 * @param receiptTotal     조건 전체의 수금 합계
 * @param outstandingTotal 조건 전체의 잔액 합계
 */
public record ReceivablePageResponse(
        List<ReceivableResponse> content,
        int page,
        int size,
        long totalElements,
        int totalPages,
        LocalDate asOf,
        BigDecimal salesTotal,
        BigDecimal receiptTotal,
        BigDecimal outstandingTotal) {

    public ReceivablePageResponse {
        content = List.copyOf(content);
    }

    public static ReceivablePageResponse of(PageResponse<ReceivableResponse> page, LocalDate asOf, ReceivableTotals totals) {
        return new ReceivablePageResponse(page.content(), page.page(), page.size(), page.totalElements(), page.totalPages(),
                asOf, totals.salesTotal(), totals.receiptTotal(), totals.outstandingTotal());
    }
}
