package com.hairlounge.mirae.domain.receivable.api;

import com.hairlounge.mirae.domain.receivable.dto.ReceivablePageResponse;
import com.hairlounge.mirae.domain.receivable.service.ReceivableQueryService;
import com.hairlounge.mirae.global.common.PageRequest;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;

/**
 * 거래처별 미수금 현황 API (T09-01 — F-RCV-01). 명세: docs/menus/M08-receivable.md 4장
 *
 * <p><b>권한</b>: 로그인 사용자 누구나 (판매 목록과 같은 금액 정보 — 보안 필터의 "로그인 필요" 기본 규칙).</p>
 */
@RestController
@RequestMapping("/api/v1/receivables")
public class ReceivableApiController {

    private final ReceivableQueryService queryService;

    public ReceivableApiController(ReceivableQueryService queryService) {
        this.queryService = queryService;
    }

    /**
     * 미수금 현황 → 200 공통 페이지 응답 + {@code asOf}(적용 기준일)·{@code salesTotal}·{@code receiptTotal}·{@code outstandingTotal}.
     *
     * @param asOf            기준일 {@code yyyy-MM-dd} (없으면 오늘)
     * @param keyword         상호·거래처 코드 부분 일치 (50자 이하)
     * @param onlyOutstanding 잔액(미수금·선수금) 있는 거래처만 — 기본 true
     * @param sort            {@code outstanding|salesTotal|lastReceiptDate|salonName[,asc|desc]} — 기본 미수금 큰 순
     */
    @GetMapping
    public ReceivablePageResponse list(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate asOf,
            @RequestParam(required = false) @Size(max = 50, message = "검색어는 50자 이하로 입력해 주세요.") String keyword,
            @RequestParam(defaultValue = "true") boolean onlyOutstanding,
            @RequestParam(defaultValue = "0") @Min(value = 0, message = "page 는 0 이상이어야 합니다.") int page,
            @RequestParam(defaultValue = "" + PageRequest.DEFAULT_SIZE)
            @Min(value = 1, message = "size 는 1 이상이어야 합니다.")
            @Max(value = PageRequest.MAX_SIZE, message = "size 는 100 이하여야 합니다.") int size,
            @RequestParam(required = false) String sort) {
        return queryService.search(asOf, keyword, onlyOutstanding, new PageRequest(page, size), sort);
    }
}
