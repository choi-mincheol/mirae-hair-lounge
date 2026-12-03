package com.hairlounge.mirae.domain.inventory.dto;

import com.hairlounge.mirae.domain.inventory.domain.InventoryReasonCode;
import com.hairlounge.mirae.domain.inventory.domain.InventoryTxnType;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * 입고·재고 조정 등록 요청 (T05-02 — F-INV-02·03, 명세: docs/menus/M06-inventory.md 4장).
 *
 * <p>필드 형식은 여기서, 유형별 조합 규칙(조정은 사유 필수, 입고에 사유 금지, 조정에 매입처 금지, 판매 유형 금지)은
 * 서비스({@code InventoryCommandService.record})에서 검사한다.</p>
 *
 * <p>컨트롤러는 이 요청에 {@code @Valid} 를 붙이지 않는다 — 조정 권한(관리자)을 입력 검증보다 <b>먼저</b> 검사한 뒤
 * 직접 검증한다 (S-042: 검증이 먼저면 권한 없는 사용자가 403 대신 400 을 받는다).</p>
 *
 * @param skuId        옵션 ID
 * @param txnType      INBOUND(입고) / ADJUST_IN(조정 증가) / ADJUST_OUT(조정 감소)
 * @param quantity     수량 1~99,999 (항상 양수, 방향은 유형)
 * @param reasonCode   조정 사유 (조정이면 필수, 입고면 보내지 않는다)
 * @param supplierName 매입처명 (입고만, 선택)
 * @param memo         메모 (선택)
 */
public record InventoryTransactionRequest(
        @NotNull(message = "옵션을 선택해 주세요.")
        Long skuId,

        @NotNull(message = "입고·조정 유형을 선택해 주세요.")
        InventoryTxnType txnType,

        @NotNull(message = "수량을 입력해 주세요.")
        @Min(value = 1, message = "수량은 1 이상이어야 합니다.")
        @Max(value = 99999, message = "수량은 99,999 이하여야 합니다.")
        Integer quantity,

        InventoryReasonCode reasonCode,

        @Size(max = 100, message = "매입처명은 100자 이하로 입력해 주세요.")
        String supplierName,

        @Size(max = 500, message = "메모는 500자 이하로 입력해 주세요.")
        String memo) {
}
