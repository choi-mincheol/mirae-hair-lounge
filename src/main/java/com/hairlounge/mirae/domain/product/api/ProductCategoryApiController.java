package com.hairlounge.mirae.domain.product.api;

import com.hairlounge.mirae.domain.product.dto.ProductCategoryCreateRequest;
import com.hairlounge.mirae.domain.product.dto.ProductCategoryResponse;
import com.hairlounge.mirae.domain.product.dto.ProductCategoryUpdateRequest;
import com.hairlounge.mirae.domain.product.service.ProductCategoryCommandService;
import com.hairlounge.mirae.domain.product.service.ProductCategoryQueryService;
import com.hairlounge.mirae.global.security.LoginUser;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.net.URI;
import java.util.List;

/**
 * 상품 카테고리 API. (T03-01 — F-PRD-01, 명세: docs/menus/M03-product.md 3.1)
 *
 * <p>권한: 조회는 로그인 사용자 모두, 등록·수정·삭제는 ADMIN.
 * 변경 요청은 URL 규칙(SecurityConfig — M03 변경 요청 ADMIN, 2026-12-03 승인)에 더해 {@code @PreAuthorize} 로 한 번 더 막는다.</p>
 */
@RestController
@RequestMapping("/api/v1/product-categories")
public class ProductCategoryApiController {

    private final ProductCategoryQueryService queryService;
    private final ProductCategoryCommandService commandService;

    public ProductCategoryApiController(ProductCategoryQueryService queryService, ProductCategoryCommandService commandService) {
        this.queryService = queryService;
        this.commandService = commandService;
    }

    /**
     * 카테고리 목록 → 200 배열 (페이지 없음 — 10개 안팎·선택 목록용).
     *
     * @param active true 면 사용 중인 카테고리만 (기본 false = 전체)
     */
    @GetMapping
    public List<ProductCategoryResponse> list(@RequestParam(defaultValue = "false") boolean active) {
        return queryService.list(active);
    }

    /** 카테고리 상세 → 200 / 404 {@code CATEGORY_NOT_FOUND} */
    @GetMapping("/{categoryId}")
    public ProductCategoryResponse detail(@PathVariable long categoryId) {
        return queryService.detail(categoryId);
    }

    /** 카테고리 등록 → 201 + Location + 상세 / 400 입력 오류 / 409 코드·이름 중복 */
    @PostMapping
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<ProductCategoryResponse> create(@AuthenticationPrincipal LoginUser actor,
                                                          @Valid @RequestBody ProductCategoryCreateRequest request) {
        ProductCategoryResponse created = commandService.create(actor.userId(), request);
        return ResponseEntity.created(URI.create("/api/v1/product-categories/" + created.categoryId())).body(created);
    }

    /** 카테고리 수정(이름·정렬 순서·사용 여부, 코드 제외) → 200 상세 / 400 / 404 / 409 이름 중복 */
    @PutMapping("/{categoryId}")
    @PreAuthorize("hasRole('ADMIN')")
    public ProductCategoryResponse update(@AuthenticationPrincipal LoginUser actor, @PathVariable long categoryId,
                                          @Valid @RequestBody ProductCategoryUpdateRequest request) {
        return commandService.update(actor.userId(), categoryId, request);
    }

    /** 카테고리 삭제 → 204 / 404 / 409 {@code CATEGORY_IN_USE} (연결된 상품 있음) */
    @DeleteMapping("/{categoryId}")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<Void> delete(@AuthenticationPrincipal LoginUser actor, @PathVariable long categoryId) {
        commandService.delete(actor.userId(), categoryId);
        return ResponseEntity.noContent().build();
    }
}
