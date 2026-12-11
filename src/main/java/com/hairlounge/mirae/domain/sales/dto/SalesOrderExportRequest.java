package com.hairlounge.mirae.domain.sales.dto;

import com.hairlounge.mirae.domain.sales.domain.SalesOrderStatus;
import com.hairlounge.mirae.global.common.ExportReasonRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;

/**
 * 판매 목록 CSV 다운로드 요청 (T09-04) — 목록 화면의 지금 검색 조건 + 사유.
 *
 * @param keyword    판매번호·상호·거래처 코드 부분 일치 (목록과 같음)
 * @param customerId 거래처 하나만
 * @param status     상태 하나만
 * @param from       판매일 시작 — <b>필수</b> (목록과 달리 비울 수 없음, 기간 최대 1년)
 * @param to         판매일 끝 — <b>필수</b>
 * @param sort       목록과 같은 정렬 ({@code orderDate|orderNo|totalAmount[,asc|desc]})
 * @param reason     다운로드 사유 (필수)
 */
public record SalesOrderExportRequest(
        @Size(max = 50, message = "검색어는 50자 이하로 입력해 주세요.") String keyword,
        Long customerId,
        SalesOrderStatus status,
        LocalDate from,
        LocalDate to,
        @Size(max = 30, message = "정렬 값이 너무 깁니다.") String sort,
        @NotNull(message = "다운로드 사유를 골라 주세요.") @Valid ExportReasonRequest reason) {
}
