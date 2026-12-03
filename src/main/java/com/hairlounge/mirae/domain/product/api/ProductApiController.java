package com.hairlounge.mirae.domain.product.api;

import com.hairlounge.mirae.domain.product.domain.SkuStatus;
import com.hairlounge.mirae.domain.product.dto.ProductCreateRequest;
import com.hairlounge.mirae.domain.product.dto.ProductResponse;
import com.hairlounge.mirae.domain.product.service.ProductCommandService;
import com.hairlounge.mirae.domain.product.service.ProductQueryService;
import com.hairlounge.mirae.domain.user.domain.UserRole;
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
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.net.URI;

/**
 * 상품 API. (T03-02 — F-PRD-02·03·04, 명세: docs/menus/M03-product.md 3.2)
 *
 * <p>권한: 조회는 로그인 사용자 모두(매입가는 관리자에게만), 등록·수정·삭제는 ADMIN.
 * 변경 요청은 URL 규칙(SecurityConfig {@code PRODUCT_MENU_APIS}, 2026-12-03 승인)에 더해 {@code @PreAuthorize} 로 한 번 더 막는다.</p>
 */
@RestController
@RequestMapping("/api/v1/products")
public class ProductApiController {

    private final ProductQueryService queryService;
    private final ProductCommandService commandService;

    public ProductApiController(ProductQueryService queryService, ProductCommandService commandService) {
        this.queryService = queryService;
        this.commandService = commandService;
    }

    /**
     * 상품 목록/검색 → 200 공통 페이지 응답 (상품 단위, 각 상품에 옵션 포함).
     *
     * @param keyword    상품명·상품코드·브랜드·옵션명·옵션 코드 부분 일치 (50자 이하)
     * @param categoryId 카테고리
     * @param status     ON_SALE(판매중 옵션이 있는 상품) / STOPPED(모두 중지된 상품)
     * @param sort       {@code productCode|productName|createdAt[,asc|desc]} (기본 productCode,asc) — 허용 외 400
     */
    @GetMapping
    public PageResponse<ProductResponse> list(
            @AuthenticationPrincipal LoginUser actor,
            @RequestParam(required = false) @Size(max = 50, message = "검색어는 50자 이하로 입력해 주세요.") String keyword,
            @RequestParam(required = false) Long categoryId,
            @RequestParam(required = false) SkuStatus status,
            @RequestParam(defaultValue = "0") @Min(value = 0, message = "page 는 0 이상이어야 합니다.") int page,
            @RequestParam(defaultValue = "" + PageRequest.DEFAULT_SIZE)
            @Min(value = 1, message = "size 는 1 이상이어야 합니다.")
            @Max(value = PageRequest.MAX_SIZE, message = "size 는 100 이하여야 합니다.") int size,
            @RequestParam(required = false) String sort) {
        return queryService.search(keyword, categoryId, status, new PageRequest(page, size), sort, isAdmin(actor));
    }

    /** 상품 상세(옵션 포함) → 200 / 404 {@code PRODUCT_NOT_FOUND} */
    @GetMapping("/{productId}")
    public ProductResponse detail(@AuthenticationPrincipal LoginUser actor, @PathVariable long productId) {
        return queryService.detail(productId, isAdmin(actor));
    }

    /**
     * 상품 + 옵션 등록 → 201 + Location + 상세 / 400 입력 오류 / 404 카테고리 없음 / 409 코드·옵션명 중복.
     */
    @PostMapping
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<ProductResponse> create(@AuthenticationPrincipal LoginUser actor,
                                                  @Valid @RequestBody ProductCreateRequest request) {
        ProductResponse created = commandService.create(actor.userId(), request);
        return ResponseEntity.created(URI.create("/api/v1/products/" + created.productId())).body(created);
    }

    /** 매입가를 보여 줄 수 있는 사용자인가 (관리자만) */
    private static boolean isAdmin(LoginUser actor) {
        return actor.role() == UserRole.ADMIN;
    }
}
