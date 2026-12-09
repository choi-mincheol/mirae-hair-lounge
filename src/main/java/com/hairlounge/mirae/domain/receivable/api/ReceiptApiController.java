package com.hairlounge.mirae.domain.receivable.api;

import com.hairlounge.mirae.domain.receivable.domain.ReceiptMethod;
import com.hairlounge.mirae.domain.receivable.dto.ReceiptCreateRequest;
import com.hairlounge.mirae.domain.receivable.dto.ReceiptPageResponse;
import com.hairlounge.mirae.domain.receivable.dto.ReceiptResponse;
import com.hairlounge.mirae.domain.receivable.service.ReceiptCommandService;
import com.hairlounge.mirae.domain.receivable.service.ReceiptQueryService;
import com.hairlounge.mirae.global.common.PageRequest;
import com.hairlounge.mirae.global.security.LoginUser;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.net.URI;
import java.time.LocalDate;

/**
 * 수금 API — 내역·한 건·등록·삭제 (T09-01 — F-RCV-02·03·04). 명세: docs/menus/M08-receivable.md 4장
 *
 * <p><b>권한</b>: 조회·등록은 로그인 사용자 누구나. 삭제(오입력 정정)는 관리자 —
 * URL 규칙({@code SecurityConfig.RECEIPT_MENU_APIS} DELETE)과 {@code @PreAuthorize} 이중 방어 (2026-12-09 승인).</p>
 */
@RestController
@RequestMapping("/api/v1/receipts")
public class ReceiptApiController {

    private final ReceiptCommandService commandService;
    private final ReceiptQueryService queryService;

    public ReceiptApiController(ReceiptCommandService commandService, ReceiptQueryService queryService) {
        this.commandService = commandService;
        this.queryService = queryService;
    }

    /**
     * 수금 내역 → 200 공통 페이지 응답 + 조건 전체 {@code amountTotal}(수금 합계).
     *
     * @param keyword    상호·거래처 코드 부분 일치 (50자 이하)
     * @param customerId 거래처 하나만
     * @param method     CASH / TRANSFER / CARD / ETC (정의되지 않은 값은 400)
     * @param from       수금일 시작 {@code yyyy-MM-dd} (포함)
     * @param to         수금일 끝 {@code yyyy-MM-dd} (포함) — 시작일보다 이르거나 기간 1년 초과면 400
     * @param sort       {@code receiptDate|amount[,asc|desc]} — 기본 수금일 최신순
     */
    @GetMapping
    public ReceiptPageResponse list(
            @RequestParam(required = false) @Size(max = 50, message = "검색어는 50자 이하로 입력해 주세요.") String keyword,
            @RequestParam(required = false) Long customerId,
            @RequestParam(required = false) ReceiptMethod method,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(defaultValue = "0") @Min(value = 0, message = "page 는 0 이상이어야 합니다.") int page,
            @RequestParam(defaultValue = "" + PageRequest.DEFAULT_SIZE)
            @Min(value = 1, message = "size 는 1 이상이어야 합니다.")
            @Max(value = PageRequest.MAX_SIZE, message = "size 는 100 이하여야 합니다.") int size,
            @RequestParam(required = false) String sort) {
        return queryService.search(keyword, customerId, method, from, to, new PageRequest(page, size), sort);
    }

    /** 수금 한 건 → 200 / 404 {@code RECEIPT_NOT_FOUND} (등록 응답의 Location 대상) */
    @GetMapping("/{receiptId}")
    public ReceiptResponse detail(@PathVariable long receiptId) {
        return queryService.detail(receiptId);
    }

    /**
     * 수금 등록 → 201 + {@code Location: /api/v1/receipts/{receiptId}} + 등록된 수금.
     * 400 입력 오류·수금일 범위(1년 전 ~ 오늘) / 404 {@code CUSTOMER_NOT_FOUND} 없거나 삭제된 거래처.
     */
    @PostMapping
    public ResponseEntity<ReceiptResponse> create(@AuthenticationPrincipal LoginUser actor,
                                                  @Valid @RequestBody ReceiptCreateRequest request) {
        ReceiptResponse created = commandService.create(actor.userId(), request);
        return ResponseEntity.created(URI.create("/api/v1/receipts/" + created.receiptId())).body(created);
    }

    /** 수금 삭제(관리자, 오입력 정정 — 논리 삭제) → 204 / 404 {@code RECEIPT_NOT_FOUND} 없거나 이미 삭제됨 */
    @DeleteMapping("/{receiptId}")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<Void> delete(@AuthenticationPrincipal LoginUser actor, @PathVariable long receiptId) {
        commandService.delete(actor.userId(), receiptId);
        return ResponseEntity.noContent().build();
    }
}
