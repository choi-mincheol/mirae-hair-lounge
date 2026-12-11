package com.hairlounge.mirae.domain.customer.dto;

import com.hairlounge.mirae.domain.customer.domain.CustomerStatus;
import com.hairlounge.mirae.global.common.ExportReasonRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * 거래처 목록 CSV 다운로드 요청 (T09-04b) — 거래처 목록의 지금 검색 조건 + 사유.
 *
 * @param keyword 상호·대표자명·거래처 코드 부분 일치 (목록과 같음)
 * @param region  영업 지역 정확히 일치
 * @param status  ACTIVE / INACTIVE
 * @param sort    목록과 같은 정렬 ({@code customerCode|salonName|createdAt[,asc|desc]})
 * @param reason  다운로드 사유 (필수)
 */
public record CustomerExportRequest(
        @Size(max = 50, message = "검색어는 50자 이하로 입력해 주세요.") String keyword,
        @Size(max = 30, message = "지역은 30자 이하로 입력해 주세요.") String region,
        CustomerStatus status,
        @Size(max = 30, message = "정렬 값이 너무 깁니다.") String sort,
        @NotNull(message = "다운로드 사유를 골라 주세요.") @Valid ExportReasonRequest reason) {
}
