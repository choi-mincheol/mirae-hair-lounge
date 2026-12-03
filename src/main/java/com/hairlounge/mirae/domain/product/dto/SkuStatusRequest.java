package com.hairlounge.mirae.domain.product.dto;

import com.hairlounge.mirae.domain.product.domain.SkuStatus;
import jakarta.validation.constraints.NotNull;

/**
 * 판매중지/재개 요청 (PATCH) — 옵션 하나 또는 상품의 모든 옵션. (T03-03, F-PRD-05)
 *
 * <p>예: {@code {"status":"STOPPED"}} — 판매중지 옵션은 판매 등록 자동완성에서 빠진다.</p>
 */
public record SkuStatusRequest(
        @NotNull(message = "판매 상태를 선택해 주세요.")
        SkuStatus status) {
}
