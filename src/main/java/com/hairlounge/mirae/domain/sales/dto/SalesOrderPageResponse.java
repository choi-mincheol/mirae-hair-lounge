package com.hairlounge.mirae.domain.sales.dto;

import com.hairlounge.mirae.domain.sales.mapper.SalesOrderTotals;
import com.hairlounge.mirae.global.common.PageResponse;

import java.math.BigDecimal;
import java.util.List;

/**
 * 판매 목록 응답 (T06-02) — 공통 페이지 응답 5개 필드 + 조건 전체 합계 2개 (F-SAL-02 "합계 금액 표시").
 *
 * <pre>{ "content": [...], "page": 0, "size": 20, "totalElements": 35, "totalPages": 2,
 *   "confirmedTotal": 1250000, "draftTotal": 90000 }</pre>
 *
 * @param confirmedTotal 조건에 맞는 확정 판매 합계 (매출, 페이지와 무관)
 * @param draftTotal     조건에 맞는 임시 저장 합계 (페이지와 무관)
 */
public record SalesOrderPageResponse(
        List<SalesOrderSummaryResponse> content,
        int page,
        int size,
        long totalElements,
        int totalPages,
        BigDecimal confirmedTotal,
        BigDecimal draftTotal) {

    public SalesOrderPageResponse {
        content = List.copyOf(content);
    }

    public static SalesOrderPageResponse of(PageResponse<SalesOrderSummaryResponse> page, SalesOrderTotals totals) {
        return new SalesOrderPageResponse(page.content(), page.page(), page.size(), page.totalElements(), page.totalPages(),
                totals.confirmedTotal(), totals.draftTotal());
    }
}
