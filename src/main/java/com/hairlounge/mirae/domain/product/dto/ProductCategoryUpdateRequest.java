package com.hairlounge.mirae.domain.product.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * 카테고리 수정 요청 — 전체 수정(PUT). ({@code PUT /api/v1/product-categories/{categoryId}}, F-PRD-01, T03-01)
 *
 * <p>카테고리 코드는 받지 않는다 — 상품코드 접두어라 등록 후 바꾸지 않는다 (2026-12-03 사용자 결정).
 * 요청에 {@code categoryCode} 를 넣어도 무시된다.</p>
 *
 * @param categoryName 카테고리명 1~50자 (앞뒤 공백은 서비스에서 제거)
 * @param sortOrder    화면 정렬 순서 0~9,999
 * @param active       사용 여부 (false 면 상품 등록 선택지에서 빠진다 — 삭제 대신 숨길 때)
 */
public record ProductCategoryUpdateRequest(
        @NotBlank(message = "카테고리 이름을 입력해 주세요.")
        @Size(max = 50, message = "카테고리 이름은 50자 이하로 입력해 주세요.")
        String categoryName,

        @NotNull(message = "정렬 순서를 입력해 주세요.")
        @Min(value = 0, message = "정렬 순서는 0 이상이어야 합니다.")
        @Max(value = 9999, message = "정렬 순서는 9999 이하여야 합니다.")
        Integer sortOrder,

        @NotNull(message = "사용 여부를 선택해 주세요.")
        Boolean active) {
}
