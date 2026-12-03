package com.hairlounge.mirae.domain.product.dto;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;

/**
 * 옵션 등록 요청 — 상품 등록의 {@code skus[]} 항목, 옵션 추가 API 의 본문. (T03-02, docs/menus/M03-product.md 3.2)
 *
 * @param skuCode       옵션 코드 (선택 — 비우면 {@code 상품코드-순번} 자동 채번, 기본 옵션은 상품코드)
 * @param optionName    옵션명 (선택 — 비우면 기본 옵션. 옵션이 2개 이상이면 서비스에서 필수로 검사)
 * @param purchasePrice 매입가 (선택 — 비우면 0)
 * @param salePrice     판매가 (필수)
 * @param safetyStock   안전재고 (선택 — 비우면 0)
 */
public record SkuCreateRequest(
        @Pattern(regexp = "^[A-Z0-9-]{3,20}$", message = "옵션 코드는 영문 대문자·숫자·하이픈 3~20자로 입력해 주세요.")
        String skuCode,

        @Size(max = 50, message = "옵션명은 50자 이하로 입력해 주세요.")
        String optionName,

        @DecimalMin(value = "0", message = "매입가는 0 이상이어야 합니다.")
        @DecimalMax(value = "99999999", message = "매입가는 99,999,999원 이하여야 합니다.")
        @Digits(integer = 8, fraction = 0, message = "매입가는 원 단위 정수로 입력해 주세요.")
        BigDecimal purchasePrice,

        @NotNull(message = "판매가를 입력해 주세요.")
        @DecimalMin(value = "0", message = "판매가는 0 이상이어야 합니다.")
        @DecimalMax(value = "99999999", message = "판매가는 99,999,999원 이하여야 합니다.")
        @Digits(integer = 8, fraction = 0, message = "판매가는 원 단위 정수로 입력해 주세요.")
        BigDecimal salePrice,

        @Min(value = 0, message = "안전재고는 0 이상이어야 합니다.")
        @Max(value = 99999, message = "안전재고는 99,999 이하여야 합니다.")
        Integer safetyStock) {
}
