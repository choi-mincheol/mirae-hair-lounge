package com.hairlounge.mirae.domain.customer.dto;

import com.hairlounge.mirae.domain.customer.domain.CustomerStatus;
import jakarta.validation.constraints.NotNull;

/**
 * 거래처 상태 변경 요청 {@code {"status":"INACTIVE"}} / {@code {"status":"ACTIVE"}}. (T04-02, F-CUS-04 — 관리자)
 *
 * <p>비활성 거래처는 판매 등록 자동완성에서 빠진다 (판매 화면 T06-04). 판매 이력이 있어 삭제할 수 없는 거래처를 숨길 때 쓴다.</p>
 */
public record CustomerStatusRequest(
        @NotNull(message = "상태를 선택해 주세요.")
        CustomerStatus status) {
}
