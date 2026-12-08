package com.hairlounge.mirae.domain.sales.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;
import java.util.List;

/**
 * 판매 수정 요청 — 임시 저장(DRAFT) 건 전체 교체 (T06-02 — F-SAL-03). 항목·규칙은 등록({@link SalesOrderCreateRequest})과 같다.
 *
 * <p>판매번호는 바뀌지 않는다 — 판매일을 바꿔도 처음 발급한 번호를 유지한다 (2026-12-08 사용자 결정, 거래처에 알린 번호 보존).
 * 금액은 받지 않고 서버가 다시 계산한다.</p>
 */
public record SalesOrderUpdateRequest(
        @NotNull(message = "거래처를 선택해 주세요.")
        Long customerId,

        @NotNull(message = "판매일을 입력해 주세요.")
        LocalDate orderDate,

        @Size(max = 500, message = "메모는 500자 이하로 입력해 주세요.")
        String memo,

        @NotNull(message = "품목을 1개 이상 입력해 주세요.")
        @Size(min = 1, max = 100, message = "품목은 1~100줄까지 입력할 수 있습니다.")
        List<@NotNull(message = "빈 품목 줄이 있습니다.") @Valid SalesOrderItemRequest> items) implements SalesOrderInput {
}
