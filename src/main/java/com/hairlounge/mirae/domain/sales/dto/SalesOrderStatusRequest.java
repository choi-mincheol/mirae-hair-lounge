package com.hairlounge.mirae.domain.sales.dto;

import com.hairlounge.mirae.domain.sales.domain.SalesOrderStatus;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * 판매 상태 변경 요청 (T06-03 — F-SAL-04 확정, F-SAL-05 취소).
 *
 * <pre>{ "status": "CONFIRMED" }
 * { "status": "CANCELED", "cancelReason": "거래처 주문 취소" }</pre>
 *
 * <p>상태와 사유의 조합(취소는 사유 필수, 확정에는 사유 없음, DRAFT 로는 못 바꿈)은 서비스가 검사해 400 으로 알린다
 * ({@code SalesOrderCommandService.checkStatusRequest}).</p>
 *
 * @param status       CONFIRMED(확정) 또는 CANCELED(취소)
 * @param cancelReason 취소 사유 (취소일 때 필수, 앞뒤 공백 제거, 200자 이하)
 */
public record SalesOrderStatusRequest(
        @NotNull(message = "바꿀 상태를 선택해 주세요.")
        SalesOrderStatus status,

        @Size(max = 200, message = "취소 사유는 200자 이하로 입력해 주세요.")
        String cancelReason) {
}
