package com.hairlounge.mirae.domain.receivable.dto;

import com.hairlounge.mirae.domain.receivable.domain.ReceiptMethod;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * 수금 등록 요청 (T09-01 — F-RCV-02). 수금일 범위(1년 전 ~ 오늘)·거래처 상태는 서비스가 검사한다.
 *
 * @param customerId  거래처 ID — 삭제된 거래처는 404, 거래중지 거래처는 가능 (외상을 받아야 하므로)
 * @param receiptDate 수금일 {@code yyyy-MM-dd}
 * @param amount      수금액 (원 단위 정수, 1원 ~ 999,999,999,999원 — 판매 합계 상한과 같다). 미수금보다 많아도 된다(선수금)
 * @param method      수금 방법 CASH / TRANSFER / CARD / ETC
 * @param memo        메모 (200자 이하, 계좌번호 등 금융정보 입력 금지)
 */
public record ReceiptCreateRequest(
        @NotNull(message = "거래처를 골라 주세요.")
        Long customerId,
        @NotNull(message = "수금일을 입력해 주세요.")
        LocalDate receiptDate,
        @NotNull(message = "수금액을 입력해 주세요.")
        @DecimalMin(value = "1", message = "수금액은 1원 이상이어야 합니다.")
        @DecimalMax(value = "999999999999", message = "수금액은 999,999,999,999원 이하여야 합니다.")
        @Digits(integer = 12, fraction = 0, message = "수금액은 원 단위 정수로 입력해 주세요.")
        BigDecimal amount,
        @NotNull(message = "수금 방법을 골라 주세요.")
        ReceiptMethod method,
        @Size(max = 200, message = "메모는 200자 이하로 입력해 주세요.")
        String memo) {
}
