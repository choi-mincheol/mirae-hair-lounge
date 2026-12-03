package com.hairlounge.mirae.domain.product.dto;

import com.hairlounge.mirae.domain.product.domain.ProductUnit;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.util.List;

/**
 * 상품 등록 요청 — 상품 공통 정보 + 옵션 1~100개. (T03-02, F-PRD-02, docs/menus/M03-product.md 3.2)
 *
 * <p>옵션 없는 상품은 옵션명을 비운 옵션 1개(기본 옵션)를 보낸다. 앞뒤 공백 제거·빈 값 정리는 서비스에서 한다.</p>
 *
 * @param productCode 상품코드 (선택 — 비우면 {@code 카테고리코드-4자리} 자동 채번)
 */
public record ProductCreateRequest(
        @Pattern(regexp = "^[A-Z0-9-]{3,16}$", message = "상품코드는 영문 대문자·숫자·하이픈 3~16자로 입력해 주세요.")
        String productCode,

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
        String memo,

        @NotNull(message = "옵션을 1개 이상 입력해 주세요.")
        @Size(min = 1, max = 100, message = "옵션은 1~100개까지 등록할 수 있습니다.")
        List<@NotNull(message = "옵션 정보를 입력해 주세요.") @Valid SkuCreateRequest> skus) {
}
