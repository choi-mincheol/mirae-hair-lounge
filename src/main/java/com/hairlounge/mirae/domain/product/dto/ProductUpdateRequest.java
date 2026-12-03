package com.hairlounge.mirae.domain.product.dto;

import com.hairlounge.mirae.domain.product.domain.ProductUnit;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * 상품 공통 정보 수정 요청 (PUT — 전체 수정). (T03-03, F-PRD-04)
 *
 * <p>상품코드는 바꾸지 않는다 (판매 이력·명세서의 코드와 어긋나지 않게). 옵션은 옵션 API 로 따로 바꾼다.</p>
 */
public record ProductUpdateRequest(
        @NotNull(message = "카테고리를 선택해 주세요.")
        Long categoryId,

        @NotBlank(message = "상품명을 입력해 주세요.")
        @Size(max = 100, message = "상품명은 100자 이하로 입력해 주세요.")
        String productName,

        @Size(max = 50, message = "브랜드는 50자 이하로 입력해 주세요.")
        String brand,

        @Size(max = 50, message = "규격은 50자 이하로 입력해 주세요.")
        String spec,

        @NotNull(message = "단위를 선택해 주세요.")
        ProductUnit unit,

        @Size(max = 500, message = "메모는 500자 이하로 입력해 주세요.")
        String memo) {
}
