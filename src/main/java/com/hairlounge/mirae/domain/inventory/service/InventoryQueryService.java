package com.hairlounge.mirae.domain.inventory.service;

import com.hairlounge.mirae.domain.inventory.domain.InventorySortColumn;
import com.hairlounge.mirae.domain.inventory.dto.InventoryResponse;
import com.hairlounge.mirae.domain.inventory.dto.InventoryValuationResponse;
import com.hairlounge.mirae.domain.inventory.mapper.InventoryMapper;
import com.hairlounge.mirae.domain.inventory.mapper.InventorySearchCondition;
import com.hairlounge.mirae.global.common.LikePattern;
import com.hairlounge.mirae.global.common.PageRequest;
import com.hairlounge.mirae.global.common.PageResponse;
import com.hairlounge.mirae.global.common.Sort;
import com.hairlounge.mirae.global.common.SortDirection;
import com.hairlounge.mirae.global.error.BusinessException;
import com.hairlounge.mirae.global.error.ErrorCode;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * 재고 현황 조회 (로그인 사용자). (T05-01 — F-INV-01, 설계: docs/menus/M06-inventory.md 2·3장)
 *
 * <p>옵션(SKU) 단위로 현재고·안전재고·최근 입고일을 보여 준다. 삭제된 상품·옵션은 빼고, 판매중지 옵션은 포함한다.
 * 재고 금액(매입가 기준, {@link #valuation})은 관리자만 (T05-04).</p>
 */
@Service
@Transactional(readOnly = true)
public class InventoryQueryService {

    /** 기본 정렬: 옵션 코드 오름차순 (같은 상품의 옵션이 모여 보인다) */
    static final Sort<InventorySortColumn> DEFAULT_SORT = new Sort<>(InventorySortColumn.SKU_CODE, SortDirection.ASC);

    private final InventoryMapper inventoryMapper;

    public InventoryQueryService(InventoryMapper inventoryMapper) {
        this.inventoryMapper = inventoryMapper;
    }

    /**
     * 재고 현황 목록.
     *
     * @param keyword     상품명·상품코드·옵션명·옵션 코드 부분 일치 (공백뿐이면 무시)
     * @param categoryId  카테고리
     * @param belowSafety true 면 안전재고 미달 옵션만 (현재고 &lt; 안전재고)
     * @param sort        {@code skuCode|productName|quantity[,asc|desc]} — 허용 외 400
     */
    public PageResponse<InventoryResponse> search(String keyword, Long categoryId, boolean belowSafety, PageRequest page, String sort) {
        Sort<InventorySortColumn> order = Sort.parse(sort, InventorySortColumn.class, DEFAULT_SORT);
        InventorySearchCondition condition = new InventorySearchCondition(LikePattern.escape(keyword), categoryId, belowSafety);

        long total = inventoryMapper.count(condition);
        List<InventoryResponse> content = total == 0 ? List.of()
                : inventoryMapper.search(condition, order, page.size(), page.offset());
        return PageResponse.of(content, page, total);
    }

    /**
     * 옵션 하나의 재고.
     *
     * @throws BusinessException 404 {@code INVENTORY_NOT_FOUND} — 옵션·상품이 없거나 삭제됨
     */
    public InventoryResponse detail(long skuId) {
        return inventoryMapper.findBySkuId(skuId)
                .orElseThrow(() -> new BusinessException(ErrorCode.INVENTORY_NOT_FOUND));
    }

    /**
     * 재고 금액 — 매입가 기준, 관리자 전용 (T05-04). 컨트롤러 {@code @PreAuthorize} 에 더해 여기서도 확인한다 (이중 방어).
     *
     * @param admin 요청자가 관리자인가
     * @throws BusinessException 403 {@code ACCESS_DENIED} — 관리자가 아님
     */
    public InventoryValuationResponse valuation(boolean admin) {
        if (!admin) {
            throw new BusinessException(ErrorCode.ACCESS_DENIED, "재고 금액은 관리자만 볼 수 있습니다.");
        }
        return inventoryMapper.valuation();
    }
}
