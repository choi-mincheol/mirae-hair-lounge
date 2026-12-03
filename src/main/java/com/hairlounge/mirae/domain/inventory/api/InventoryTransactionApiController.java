package com.hairlounge.mirae.domain.inventory.api;

import com.hairlounge.mirae.domain.inventory.domain.InventoryTxnType;
import com.hairlounge.mirae.domain.inventory.dto.InventoryHistoryResponse;
import com.hairlounge.mirae.domain.inventory.dto.InventoryTransactionRequest;
import com.hairlounge.mirae.domain.inventory.dto.InventoryTransactionResponse;
import com.hairlounge.mirae.domain.inventory.service.InventoryCommandService;
import com.hairlounge.mirae.domain.inventory.service.InventoryHistoryQueryService;
import com.hairlounge.mirae.domain.user.domain.UserRole;
import com.hairlounge.mirae.global.common.PageRequest;
import com.hairlounge.mirae.global.common.PageResponse;
import com.hairlounge.mirae.global.error.BusinessException;
import com.hairlounge.mirae.global.error.ErrorCode;
import com.hairlounge.mirae.global.error.FieldErrorDetail;
import com.hairlounge.mirae.global.security.LoginUser;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validator;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.net.URI;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import java.util.Set;

/**
 * 재고 변동 API — 입고·조정 등록 (T05-02 — F-INV-02·03), 이력 목록·한 건 조회 (T05-03 — F-INV-04, 로그인 사용자).
 * 명세: docs/menus/M06-inventory.md 4장
 *
 * <p><b>권한</b>: 입고는 로그인 사용자, 조정(ADJUST_IN·ADJUST_OUT)은 관리자. 같은 URL 에서 본문의 유형으로 갈리므로
 * 보안 필터의 URL 규칙으로는 나눌 수 없다 (2026-12-03 사용자 결정 A안: URL 하나 + 코드 검사, SecurityConfig 변경 없음).</p>
 *
 * <p><b>순서가 중요하다</b> (S-042): 본문에 {@code @Valid} 를 붙이면 입력 검증이 권한 검사보다 먼저 실행되어,
 * 일반 사용자가 형식이 틀린 조정 요청을 보내면 403 대신 400 을 받는다. 그래서 ① 조정 권한 → ② 입력 검증 → ③ 처리 순으로 직접 실행한다.
 * 서비스도 조정 권한을 한 번 더 검사한다 (이중 방어).</p>
 */
@RestController
@RequestMapping("/api/v1/inventory-transactions")
public class InventoryTransactionApiController {

    private final InventoryCommandService commandService;
    private final InventoryHistoryQueryService historyService;
    private final Validator validator;

    public InventoryTransactionApiController(InventoryCommandService commandService, InventoryHistoryQueryService historyService,
                                             Validator validator) {
        this.commandService = commandService;
        this.historyService = historyService;
        this.validator = validator;
    }

    /**
     * 재고 이력 목록 → 200 공통 페이지 응답, 최신순 고정 (T05-03).
     *
     * @param keyword 상품명·상품코드·옵션명·옵션 코드 부분 일치 (50자 이하)
     * @param skuId   옵션 하나만
     * @param txnType 유형 하나만 (정의되지 않은 값은 400)
     * @param from    시작일 {@code yyyy-MM-dd} (한국 날짜, 포함)
     * @param to      종료일 {@code yyyy-MM-dd} (포함) — 시작일보다 이르거나 기간 1년 초과면 400
     */
    @GetMapping
    public PageResponse<InventoryHistoryResponse> list(
            @RequestParam(required = false) @Size(max = 50, message = "검색어는 50자 이하로 입력해 주세요.") String keyword,
            @RequestParam(required = false) Long skuId,
            @RequestParam(required = false) InventoryTxnType txnType,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(defaultValue = "0") @Min(value = 0, message = "page 는 0 이상이어야 합니다.") int page,
            @RequestParam(defaultValue = "" + PageRequest.DEFAULT_SIZE)
            @Min(value = 1, message = "size 는 1 이상이어야 합니다.")
            @Max(value = PageRequest.MAX_SIZE, message = "size 는 100 이하여야 합니다.") int size) {
        return historyService.search(keyword, skuId, txnType, from, to, new PageRequest(page, size));
    }

    /** 이력 한 건 → 200 / 404 {@code RESOURCE_NOT_FOUND} (T05-03, 등록 응답의 Location 대상) */
    @GetMapping("/{txnId}")
    public InventoryHistoryResponse detail(@PathVariable long txnId) {
        return historyService.detail(txnId);
    }

    /**
     * 입고·조정 등록 → 201 + Location + {txnId, skuId, txnType, quantity, quantityAfter}.
     * 403 조정 권한 없음 / 400 입력 오류·판매 유형·사유 조합 / 404 옵션 없음·삭제됨 / 409 {@code INSUFFICIENT_STOCK}.
     */
    @PostMapping
    public ResponseEntity<InventoryTransactionResponse> create(@AuthenticationPrincipal LoginUser actor,
                                                               @RequestBody InventoryTransactionRequest request) {
        boolean admin = actor.role() == UserRole.ADMIN;
        // ① 권한 먼저 — 유형이 조정이면 관리자만 (본문의 다른 값이 틀려도 403)
        if (request.txnType() != null && request.txnType().isAdjustment() && !admin) {
            throw new BusinessException(ErrorCode.ACCESS_DENIED, "재고 조정은 관리자만 할 수 있습니다.");
        }
        // ② 입력 형식 검증 (@Valid 와 같은 규칙·응답 형식: 400 INVALID_INPUT + errors[])
        validate(request);
        // ③ 처리
        InventoryTransactionResponse created = commandService.record(actor.userId(), admin, request);
        return ResponseEntity.created(URI.create("/api/v1/inventory-transactions/" + created.txnId())).body(created);
    }

    /** 요청 record 의 검증 어노테이션을 실행하고, 어긋나면 항목별 사유(필드 이름순)를 담아 400 */
    private void validate(InventoryTransactionRequest request) {
        Set<ConstraintViolation<InventoryTransactionRequest>> violations = validator.validate(request);
        if (violations.isEmpty()) {
            return;
        }
        List<FieldErrorDetail> errors = violations.stream()
                .map(v -> new FieldErrorDetail(v.getPropertyPath().toString(), v.getMessage()))
                .sorted(Comparator.comparing(FieldErrorDetail::field).thenComparing(FieldErrorDetail::reason))
                .toList();
        throw new BusinessException(ErrorCode.INVALID_INPUT, null, errors);
    }
}
