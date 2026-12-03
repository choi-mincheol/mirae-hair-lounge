package com.hairlounge.mirae.domain.product.dto;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;

/**
 * 옵션 수정 요청 (PUT — 전체 수정). (T03-03, F-PRD-04)
 *
 * <p>옵션 코드는 바꾸지 않는다. 가격을 바꿔도 과거 판매는 그대로다 (판매 품목에 단가·옵션명 스냅샷).</p>
 *
 * @param optionName 옵션명 — 비우면 기본 옵션(옵션명 없음). 상품의 유일한 옵션일 때만 비울 수 있다 (서비스에서 검사)
 */
public record SkuUpdateRequest(
        @Size(max = 50, message = "옵션명은 50자 이하로 입력해 주세요.")
        String optionName,

        @NotNull(message = "매입가를 입력해 주세요.")
        @DecimalMin(value = "0", message = "매입가는 0 이상이어야 합니다.")
        @DecimalMax(value = "99999999", message = "매입가는 99,999,999원 이하여야 합니다.")
        @Digits(integer = 8, fraction = 0, message = "매입가는 원 단위 정수로 입력해 주세요.")
        BigDecimal purchasePrice,

        @NotNull(message = "판매가를 입력해 주세요.")
        @DecimalMin(value = "0", message = "판매가는 0 이상이어야 합니다.")
        @DecimalMax(value = "99999999", message = "판매가는 99,999,999원 이하여야 합니다.")
        @Digits(integer = 8, fraction = 0, message = "판매가는 원 단위 정수로 입력해 주세요.")
        BigDecimal salePrice,

        @NotNull(message = "안전재고를 입력해 주세요.")
        @Min(value = 0, message = "안전재고는 0 이상이어야 합니다.")
        @Max(value = 99999, message = "안전재고는 99,999 이하여야 합니다.")
        Integer safetyStock,

        @NotNull(message = "정렬 순서를 입력해 주세요.")
        @Min(value = 0, message = "정렬 순서는 0 이상이어야 합니다.")
        @Max(value = 9999, message = "정렬 순서는 9,999 이하여야 합니다.")
        Integer sortOrder) {
}
