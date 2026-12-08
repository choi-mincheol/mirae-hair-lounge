package com.hairlounge.mirae.domain.sales.api;

import com.hairlounge.mirae.domain.sales.domain.SalesOrderStatus;
import com.hairlounge.mirae.domain.sales.dto.SalesOrderCreateRequest;
import com.hairlounge.mirae.domain.sales.dto.SalesOrderPageResponse;
import com.hairlounge.mirae.domain.sales.dto.SalesOrderResponse;
import com.hairlounge.mirae.domain.sales.dto.SalesOrderStatusRequest;
import com.hairlounge.mirae.domain.sales.dto.SalesOrderUpdateRequest;
import com.hairlounge.mirae.domain.sales.service.SalesOrderCommandService;
import com.hairlounge.mirae.domain.sales.service.SalesOrderQueryService;
import com.hairlounge.mirae.domain.user.domain.UserRole;
import com.hairlounge.mirae.global.common.PageRequest;
import com.hairlounge.mirae.global.security.LoginUser;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.net.URI;
import java.time.LocalDate;

/**
 * 판매 API — 등록(임시 저장) (T06-01 — F-SAL-01), 목록·상세·수정·삭제 (T06-02 — F-SAL-02·03), 확정·취소 (T06-03 — F-SAL-04·05).
 * 명세: docs/menus/M05-sales.md 4장
 *
 * <p><b>권한</b>: 모두 로그인 사용자 누구나 (보안 필터의 "로그인 필요" 기본 규칙 — SecurityConfig 변경 없음).
 * 임시 저장 건 수정·삭제도 누구나 (2026-12-08 사용자 결정). 취소는 일반 사용자면 본인 등록 건만 — 서비스가 403 으로 막는다
 * (본문 값에 따른 권한이라 URL 규칙으로 나눌 수 없음, SecurityConfig 변경 없음).
 * 본문 값에 따라 권한이 갈리지 않으므로 {@code @Valid} 로 입력 형식을 먼저 검증한다.</p>
 */
@RestController
@RequestMapping("/api/v1/sales-orders")
public class SalesOrderApiController {

    private final SalesOrderCommandService commandService;
    private final SalesOrderQueryService queryService;

    public SalesOrderApiController(SalesOrderCommandService commandService, SalesOrderQueryService queryService) {
        this.commandService = commandService;
        this.queryService = queryService;
    }

    /**
     * 판매 목록 → 200 공통 페이지 응답 + 조건 전체의 {@code confirmedTotal}(확정 합계)·{@code draftTotal}(임시 저장 합계).
     *
     * @param keyword    판매번호·상호·거래처 코드 부분 일치 (50자 이하)
     * @param customerId 거래처 하나만 (거래처별 판매 이력)
     * @param status     DRAFT / CONFIRMED / CANCELED (정의되지 않은 값은 400)
     * @param from       판매일 시작 {@code yyyy-MM-dd} (포함)
     * @param to         판매일 끝 {@code yyyy-MM-dd} (포함) — 시작일보다 이르거나 기간 1년 초과면 400
     * @param sort       {@code orderDate|orderNo|totalAmount[,asc|desc]} — 기본 판매일 최신순
     */
    @GetMapping
    public SalesOrderPageResponse list(
            @RequestParam(required = false) @Size(max = 50, message = "검색어는 50자 이하로 입력해 주세요.") String keyword,
            @RequestParam(required = false) Long customerId,
            @RequestParam(required = false) SalesOrderStatus status,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(defaultValue = "0") @Min(value = 0, message = "page 는 0 이상이어야 합니다.") int page,
            @RequestParam(defaultValue = "" + PageRequest.DEFAULT_SIZE)
            @Min(value = 1, message = "size 는 1 이상이어야 합니다.")
            @Max(value = PageRequest.MAX_SIZE, message = "size 는 100 이하여야 합니다.") int size,
            @RequestParam(required = false) String sort) {
        return queryService.search(keyword, customerId, status, from, to, new PageRequest(page, size), sort);
    }

    /** 판매 상세(품목 포함) → 200 / 404 {@code SALES_ORDER_NOT_FOUND} (등록 응답의 Location 대상) */
    @GetMapping("/{orderId}")
    public SalesOrderResponse detail(@PathVariable long orderId) {
        return queryService.detail(orderId);
    }

    /**
     * 판매 등록 → 201 + {@code Location: /api/v1/sales-orders/{orderId}} + 등록된 판매(서버 계산 금액·판매번호·품목).
     * 400 입력 오류·판매일 범위·같은 옵션 단가 다름 / 404 거래처·옵션 없음 / 409 비활성 거래처·판매중지 옵션.
     */
    @PostMapping
    public ResponseEntity<SalesOrderResponse> create(@AuthenticationPrincipal LoginUser actor,
                                                     @Valid @RequestBody SalesOrderCreateRequest request) {
        SalesOrderResponse created = commandService.create(actor.userId(), request);
        return ResponseEntity.created(URI.create("/api/v1/sales-orders/" + created.orderId())).body(created);
    }

    /**
     * 임시 저장 판매 전체 수정 → 200 + 수정된 상세. 판매번호는 그대로.
     * 404 없음 / 409 {@code INVALID_ORDER_STATUS} 확정·취소 건 / 그 밖의 400·404·409 는 등록과 같다.
     */
    @PutMapping("/{orderId}")
    public SalesOrderResponse update(@AuthenticationPrincipal LoginUser actor, @PathVariable long orderId,
                                     @Valid @RequestBody SalesOrderUpdateRequest request) {
        return commandService.update(actor.userId(), orderId, request);
    }

    /**
     * 판매 확정·취소 → 200 + 바뀐 상세.
     * <ul>
     *   <li>{@code {"status":"CONFIRMED"}}: 임시 저장만, 재고 차감 + 재고 이력 SALE_OUT</li>
     *   <li>{@code {"status":"CANCELED","cancelReason":"…"}}: 확정만, 재고 복원 + SALE_CANCEL_IN. 일반 사용자는 본인 등록 건만(403)</li>
     * </ul>
     * 400 조합 오류 / 404 없음 / 409 {@code INVALID_ORDER_STATUS}·{@code CUSTOMER_INACTIVE}·{@code PRODUCT_SKU_STOPPED}·{@code INSUFFICIENT_STOCK}
     */
    @PatchMapping("/{orderId}")
    public SalesOrderResponse changeStatus(@AuthenticationPrincipal LoginUser actor, @PathVariable long orderId,
                                           @Valid @RequestBody SalesOrderStatusRequest request) {
        return commandService.changeStatus(actor.userId(), actor.role() == UserRole.ADMIN, orderId, request);
    }

    /** 임시 저장 판매 삭제 → 204 / 404 없음 / 409 {@code INVALID_ORDER_STATUS} 확정·취소 건 */
    @DeleteMapping("/{orderId}")
    public ResponseEntity<Void> delete(@AuthenticationPrincipal LoginUser actor, @PathVariable long orderId) {
        commandService.delete(actor.userId(), orderId);
        return ResponseEntity.noContent().build();
    }
}
