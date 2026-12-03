package com.hairlounge.mirae.domain.customer.api;

import com.hairlounge.mirae.domain.customer.domain.CustomerStatus;
import com.hairlounge.mirae.domain.customer.dto.CustomerCreateRequest;
import com.hairlounge.mirae.domain.customer.dto.CustomerResponse;
import com.hairlounge.mirae.domain.customer.dto.CustomerStatusRequest;
import com.hairlounge.mirae.domain.customer.dto.CustomerSummaryResponse;
import com.hairlounge.mirae.domain.customer.dto.CustomerUpdateRequest;
import com.hairlounge.mirae.domain.customer.service.CustomerCommandService;
import com.hairlounge.mirae.domain.customer.service.CustomerQueryService;
import com.hairlounge.mirae.global.common.PageRequest;
import com.hairlounge.mirae.global.common.PageResponse;
import com.hairlounge.mirae.global.security.LoginUser;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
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

/**
 * 거래처 API. (T04-01 — F-CUS-01·02·03 등록·목록·상세, T04-02 — F-CUS-03·04 수정·비활성·삭제, 명세: docs/menus/M04-customer.md 4장)
 *
 * <p>권한: 조회·등록·수정은 로그인 사용자, 상태 변경(비활성/활성)·삭제는 ADMIN ({@code @PreAuthorize}).
 * 변경 API 는 갱신된 상세를 돌려준다 — 화면이 다시 조회하지 않고 그 행만 바꿀 수 있게. 삭제는 204.</p>
 *
 * <p>개인정보: 목록은 대표자명·휴대폰 마스킹, 상세는 휴대폰 마스킹 — {@code unmask=true} 일 때만 원문을 주고 조회를 기록한다.</p>
 */
@RestController
@RequestMapping("/api/v1/customers")
public class CustomerApiController {

    private final CustomerQueryService queryService;
    private final CustomerCommandService commandService;

    public CustomerApiController(CustomerQueryService queryService, CustomerCommandService commandService) {
        this.queryService = queryService;
        this.commandService = commandService;
    }

    /**
     * 거래처 목록/검색 → 200 공통 페이지 응답 (개인정보 마스킹).
     *
     * @param keyword 상호·대표자명·거래처 코드 부분 일치 (50자 이하)
     * @param region  영업 지역 (정확히 일치, 30자 이하)
     * @param status  ACTIVE / INACTIVE (없으면 전체)
     * @param sort    {@code customerCode|salonName|createdAt[,asc|desc]} (기본 customerCode,asc) — 허용 외 400
     */
    @GetMapping
    public PageResponse<CustomerSummaryResponse> list(
            @RequestParam(required = false) @Size(max = 50, message = "검색어는 50자 이하로 입력해 주세요.") String keyword,
            @RequestParam(required = false) @Size(max = 30, message = "지역은 30자 이하로 입력해 주세요.") String region,
            @RequestParam(required = false) CustomerStatus status,
            @RequestParam(defaultValue = "0") @Min(value = 0, message = "page 는 0 이상이어야 합니다.") int page,
            @RequestParam(defaultValue = "" + PageRequest.DEFAULT_SIZE)
            @Min(value = 1, message = "size 는 1 이상이어야 합니다.")
            @Max(value = PageRequest.MAX_SIZE, message = "size 는 100 이하여야 합니다.") int size,
            @RequestParam(required = false) String sort) {
        return queryService.search(keyword, region, status, new PageRequest(page, size), sort);
    }

    /**
     * 거래처 상세 → 200 / 404 {@code CUSTOMER_NOT_FOUND}.
     *
     * @param unmask true 면 대표자 휴대폰 원문 (조회 기록이 남는다)
     */
    @GetMapping("/{customerId}")
    public CustomerResponse detail(@AuthenticationPrincipal LoginUser actor, @PathVariable long customerId,
                                   @RequestParam(defaultValue = "false") boolean unmask) {
        return queryService.detail(actor.userId(), customerId, unmask);
    }

    /** 거래처 등록 → 201 + Location + 상세 / 400 입력 오류 / 409 {@code BUSINESS_NO_DUPLICATED} */
    @PostMapping
    public ResponseEntity<CustomerResponse> create(@AuthenticationPrincipal LoginUser actor,
                                                   @Valid @RequestBody CustomerCreateRequest request) {
        CustomerResponse created = commandService.create(actor.userId(), request);
        return ResponseEntity.created(URI.create("/api/v1/customers/" + created.customerId())).body(created);
    }

    /** 거래처 전체 수정(코드·상태 제외) → 200 상세 / 400 / 404 / 409 {@code BUSINESS_NO_DUPLICATED} */
    @PutMapping("/{customerId}")
    public CustomerResponse update(@AuthenticationPrincipal LoginUser actor, @PathVariable long customerId,
                                   @Valid @RequestBody CustomerUpdateRequest request) {
        return commandService.update(actor.userId(), customerId, request);
    }

    /** 거래 상태 변경 ({@code {"status":"INACTIVE"}}) → 200 상세 / 400 / 404 — 관리자 */
    @PatchMapping("/{customerId}")
    @PreAuthorize("hasRole('ADMIN')")
    public CustomerResponse changeStatus(@AuthenticationPrincipal LoginUser actor, @PathVariable long customerId,
                                         @Valid @RequestBody CustomerStatusRequest request) {
        return commandService.changeStatus(actor.userId(), customerId, request);
    }

    /** 거래처 논리 삭제 → 204 / 404 — 관리자 */
    @DeleteMapping("/{customerId}")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<Void> delete(@AuthenticationPrincipal LoginUser actor, @PathVariable long customerId) {
        commandService.delete(actor.userId(), customerId);
        return ResponseEntity.noContent().build();
    }
}
