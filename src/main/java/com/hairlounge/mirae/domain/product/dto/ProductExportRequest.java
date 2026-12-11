package com.hairlounge.mirae.domain.product.dto;

import com.hairlounge.mirae.domain.product.domain.SkuStatus;
import com.hairlounge.mirae.global.common.ExportReasonRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * 상품 목록 CSV 다운로드 요청 (T09-04b) — 상품 목록의 지금 검색 조건 + 사유.
 *
 * @param keyword    상품명·상품코드·브랜드·옵션명·옵션 코드 부분 일치 (목록과 같음)
 * @param categoryId 카테고리
 * @param status     ON_SALE(판매중 옵션이 있는 상품) / STOPPED(모두 중지된 상품)
 * @param sort       목록과 같은 정렬 ({@code productCode|productName|createdAt[,asc|desc]})
 * @param reason     다운로드 사유 (필수)
 */
public record ProductExportRequest(
        @Size(max = 50, message = "검색어는 50자 이하로 입력해 주세요.") String keyword,
        Long categoryId,
        SkuStatus status,
        @Size(max = 30, message = "정렬 값이 너무 깁니다.") String sort,
        @NotNull(message = "다운로드 사유를 골라 주세요.") @Valid ExportReasonRequest reason) {
}
