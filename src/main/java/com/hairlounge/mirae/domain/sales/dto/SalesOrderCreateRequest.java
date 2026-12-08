package com.hairlounge.mirae.domain.sales.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;
import java.util.List;

/**
 * 판매 등록(임시 저장) 요청 (T06-01 — F-SAL-01, 명세: docs/menus/M05-sales.md 4장).
 *
 * <p>합계·공급가액·세액은 받지 않는다 — 보내도 무시하고 서버가 계산한다 (클라이언트 금액 조작 방지).
 * 판매일 범위(1년 전 ~ 30일 후)·거래처/옵션 상태·같은 옵션 줄 처리는 서비스({@code SalesOrderCommandService.create})가 검사한다.</p>
 *
 * @param customerId 거래처 ID (거래중인 거래처만)
 * @param orderDate  판매일 {@code yyyy-MM-dd} (한국 날짜) — 판매번호의 날짜가 된다
 * @param memo       메모 (선택, 500자 이하)
 * @param items      품목 1~100줄
 */
public record SalesOrderCreateRequest(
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
