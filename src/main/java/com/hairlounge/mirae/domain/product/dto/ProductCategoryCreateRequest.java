package com.hairlounge.mirae.domain.product.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * 카테고리 등록 요청. ({@code POST /api/v1/product-categories}, F-PRD-01, T03-01)
 *
 * @param categoryCode 카테고리 코드 = 상품코드 접두어 — 영문 대문자 2~5자 (DB CHECK 와 같은 규칙). 등록 후 바꿀 수 없다
 * @param categoryName 카테고리명 1~50자 (앞뒤 공백은 서비스에서 제거)
 * @param sortOrder    화면 정렬 순서 0~9,999 (작을수록 앞)
 */
public record ProductCategoryCreateRequest(
        @NotBlank(message = "카테고리 코드를 입력해 주세요.")
        @Pattern(regexp = "^[A-Z]{2,5}$", message = "카테고리 코드는 영문 대문자 2~5자로 입력해 주세요.")
        String categoryCode,

        @NotBlank(message = "카테고리 이름을 입력해 주세요.")
        @Size(max = 50, message = "카테고리 이름은 50자 이하로 입력해 주세요.")
        String categoryName,

        @NotNull(message = "정렬 순서를 입력해 주세요.")
        @Min(value = 0, message = "정렬 순서는 0 이상이어야 합니다.")
        @Max(value = 9999, message = "정렬 순서는 9999 이하여야 합니다.")
        Integer sortOrder) {
}
