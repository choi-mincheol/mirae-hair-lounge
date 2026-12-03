package com.hairlounge.mirae.domain.inventory.api;

import com.hairlounge.mirae.domain.inventory.dto.InventoryResponse;
import com.hairlounge.mirae.domain.inventory.service.InventoryQueryService;
import com.hairlounge.mirae.global.common.PageRequest;
import com.hairlounge.mirae.global.common.PageResponse;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 재고 현황 API. (T05-01 — F-INV-01, 명세: docs/menus/M06-inventory.md, docs/04-api-spec.md 재고)
 *
 * <p>권한: 로그인 사용자 모두 (SecurityConfig 의 "그 밖의 요청은 로그인" 규칙). 매입가·재고 금액은 담지 않는다.
 * 입고·조정 등록(POST /api/v1/inventory-transactions)은 T05-02 에서 추가한다.</p>
 */
@RestController
@RequestMapping("/api/v1/inventories")
public class InventoryApiController {

    private final InventoryQueryService queryService;

    public InventoryApiController(InventoryQueryService queryService) {
        this.queryService = queryService;
    }

    /**
     * 재고 현황 목록 → 200 공통 페이지 응답 (옵션 단위).
     *
     * @param keyword     상품명·상품코드·옵션명·옵션 코드 부분 일치 (50자 이하)
     * @param categoryId  카테고리
     * @param belowSafety true 면 안전재고 미달 옵션만 (기본 false)
     * @param sort        {@code skuCode|productName|quantity[,asc|desc]} (기본 skuCode,asc) — 허용 외 400
     */
    @GetMapping
    public PageResponse<InventoryResponse> list(
            @RequestParam(required = false) @Size(max = 50, message = "검색어는 50자 이하로 입력해 주세요.") String keyword,
            @RequestParam(required = false) Long categoryId,
            @RequestParam(defaultValue = "false") boolean belowSafety,
            @RequestParam(defaultValue = "0") @Min(value = 0, message = "page 는 0 이상이어야 합니다.") int page,
            @RequestParam(defaultValue = "" + PageRequest.DEFAULT_SIZE)
            @Min(value = 1, message = "size 는 1 이상이어야 합니다.")
            @Max(value = PageRequest.MAX_SIZE, message = "size 는 100 이하여야 합니다.") int size,
            @RequestParam(required = false) String sort) {
        return queryService.search(keyword, categoryId, belowSafety, new PageRequest(page, size), sort);
    }

    /** 옵션 하나의 재고 → 200 / 404 {@code INVENTORY_NOT_FOUND} */
    @GetMapping("/{skuId}")
    public InventoryResponse detail(@PathVariable long skuId) {
        return queryService.detail(skuId);
    }
}
