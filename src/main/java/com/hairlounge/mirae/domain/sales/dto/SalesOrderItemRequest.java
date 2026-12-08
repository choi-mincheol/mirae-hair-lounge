package com.hairlounge.mirae.domain.sales.dto;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

import java.math.BigDecimal;

/**
 * 판매 품목 한 줄 요청 (T06-01 — F-SAL-01).
 *
 * <p>금액(amount)은 받지 않는다 — 보내도 무시하고 서버가 수량 × 단가로 계산한다.</p>
 *
 * @param skuId     옵션 ID (재고 단위)
 * @param quantity  수량 1~99,999
 * @param unitPrice 단가 (부가세 포함, 원 단위). <b>비우면 옵션 판매가</b>. 직접 입력은 0 ~ 1억 원 — 기준가와 다르면 기록이 남는다
 */
public record SalesOrderItemRequest(
        @NotNull(message = "옵션을 선택해 주세요.")
        Long skuId,

        @NotNull(message = "수량을 입력해 주세요.")
        @Min(value = 1, message = "수량은 1 이상이어야 합니다.")
        @Max(value = 99999, message = "수량은 99,999 이하여야 합니다.")
        Integer quantity,

        @DecimalMin(value = "0", message = "단가는 0 이상이어야 합니다.")
        @DecimalMax(value = "100000000", message = "단가는 1억 원 이하여야 합니다.")
        @Digits(integer = 9, fraction = 0, message = "단가는 원 단위 정수로 입력해 주세요.")
        BigDecimal unitPrice) {
}
