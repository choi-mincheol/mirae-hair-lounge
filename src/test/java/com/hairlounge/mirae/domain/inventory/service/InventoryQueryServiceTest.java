package com.hairlounge.mirae.domain.inventory.service;

import com.hairlounge.mirae.domain.inventory.domain.InventorySortColumn;
import com.hairlounge.mirae.domain.inventory.dto.InventoryResponse;
import com.hairlounge.mirae.domain.inventory.mapper.InventoryMapper;
import com.hairlounge.mirae.domain.inventory.mapper.InventorySearchCondition;
import com.hairlounge.mirae.domain.product.domain.ProductUnit;
import com.hairlounge.mirae.domain.product.domain.SkuStatus;
import com.hairlounge.mirae.global.common.PageRequest;
import com.hairlounge.mirae.global.common.PageResponse;
import com.hairlounge.mirae.global.common.Sort;
import com.hairlounge.mirae.global.common.SortDirection;
import com.hairlounge.mirae.global.error.BusinessException;
import com.hairlounge.mirae.global.error.ErrorCode;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

/**
 * {@link InventoryQueryService} 단위 테스트 — 검색 조건 정리·정렬·페이지, 상세 404. (T05-01)
 */
class InventoryQueryServiceTest {

    private final InventoryMapper mapper = mock(InventoryMapper.class);
    private final InventoryQueryService service = new InventoryQueryService(mapper);

    @Test
    @DisplayName("목록: 검색어 LIKE 이스케이프·카테고리·미달 필터를 조건으로, 정렬·페이지를 넘기고 공통 페이지 응답으로 감싼다")
    void search() {
        InventorySearchCondition expected = new InventorySearchCondition("100\\%", 3L, true);
        Sort<InventorySortColumn> quantityDesc = new Sort<>(InventorySortColumn.QUANTITY, SortDirection.DESC);
        given(mapper.count(expected)).willReturn(21L);
        given(mapper.search(expected, quantityDesc, 20, 20L)).willReturn(List.of(row(7L)));

        PageResponse<InventoryResponse> page = service.search(" 100% ", 3L, true, new PageRequest(1, 20), "quantity,desc");

        assertThat(page.content()).extracting(InventoryResponse::skuId).containsExactly(7L);
        assertThat(page.totalElements()).isEqualTo(21L);
        assertThat(page.totalPages()).isEqualTo(2);
    }

    @Test
    @DisplayName("목록: 정렬을 안 주면 옵션 코드 오름차순, 공백뿐인 검색어는 조건 없음, 0건이면 목록 조회를 생략한다")
    void defaultsAndEmpty() {
        InventorySearchCondition expected = new InventorySearchCondition(null, null, false);
        given(mapper.count(expected)).willReturn(0L);

        PageResponse<InventoryResponse> page = service.search("   ", null, false, new PageRequest(0, 20), null);

        assertThat(page.content()).isEmpty();
        assertThat(InventoryQueryService.DEFAULT_SORT).isEqualTo(new Sort<>(InventorySortColumn.SKU_CODE, SortDirection.ASC));
        verify(mapper, never()).search(any(), any(), anyInt(), anyLong());
    }

    @Test
    @DisplayName("목록: 허용하지 않은 정렬 컬럼(예: 매입가)은 400 INVALID_INPUT")
    void rejectsUnknownSort() {
        assertThatThrownBy(() -> service.search(null, null, false, new PageRequest(0, 20), "purchasePrice,desc"))
                .isInstanceOfSatisfying(BusinessException.class, e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.INVALID_INPUT));
    }

    @Test
    @DisplayName("상세: 있으면 그대로 / 없거나 삭제된 옵션이면 404 INVENTORY_NOT_FOUND")
    void detail() {
        given(mapper.findBySkuId(7L)).willReturn(Optional.of(row(7L)));
        given(mapper.findBySkuId(8L)).willReturn(Optional.empty());

        assertThat(service.detail(7L).skuId()).isEqualTo(7L);
        assertThatThrownBy(() -> service.detail(8L))
                .isInstanceOfSatisfying(BusinessException.class, e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.INVENTORY_NOT_FOUND));
    }

    private static InventoryResponse row(long skuId) {
        return new InventoryResponse(skuId, "CLR-0001-01", 1L, "CLR-0001", "염모제", "6N", 2L, "염모제", ProductUnit.EA,
                3, 10, true, null, SkuStatus.ON_SALE);
    }
}
