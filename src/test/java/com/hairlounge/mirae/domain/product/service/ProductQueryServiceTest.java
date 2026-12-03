package com.hairlounge.mirae.domain.product.service;

import com.hairlounge.mirae.domain.product.domain.ProductSortColumn;
import com.hairlounge.mirae.domain.product.domain.ProductUnit;
import com.hairlounge.mirae.domain.product.domain.SkuStatus;
import com.hairlounge.mirae.domain.product.dto.ProductResponse;
import com.hairlounge.mirae.domain.product.mapper.ProductMapper;
import com.hairlounge.mirae.domain.product.mapper.ProductRow;
import com.hairlounge.mirae.domain.product.mapper.ProductSearchCondition;
import com.hairlounge.mirae.domain.product.mapper.ProductSkuMapper;
import com.hairlounge.mirae.domain.product.mapper.ProductSkuRow;
import com.hairlounge.mirae.global.common.PageRequest;
import com.hairlounge.mirae.global.common.PageResponse;
import com.hairlounge.mirae.global.common.Sort;
import com.hairlounge.mirae.global.common.SortDirection;
import com.hairlounge.mirae.global.error.BusinessException;
import com.hairlounge.mirae.global.error.ErrorCode;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

/**
 * {@link ProductQueryService} 단위 테스트. (T03-02 — Mapper 는 Mock)
 */
class ProductQueryServiceTest {

    private static final OffsetDateTime T = OffsetDateTime.of(2026, 12, 3, 10, 0, 0, 0, ZoneOffset.UTC);

    private final ProductMapper productMapper = mock(ProductMapper.class);
    private final ProductSkuMapper skuMapper = mock(ProductSkuMapper.class);
    private final ProductQueryService service = new ProductQueryService(productMapper, skuMapper);

    @Test
    @DisplayName("목록: 옵션은 한 번의 조회로 읽어 상품별로 묶고(상품·옵션 순서 유지), 조건·정렬·페이지를 그대로 넘긴다")
    void searchGroupsSkus() {
        ProductSearchCondition cond = new ProductSearchCondition("7N", 2L, SkuStatus.ON_SALE);
        given(productMapper.count(cond)).willReturn(2L);
        given(productMapper.search(eq(cond), eq(new Sort<>(ProductSortColumn.PRODUCT_NAME, SortDirection.DESC)), eq(20), eq(20L)))
                .willReturn(List.of(row(5L), row(3L)));
        given(skuMapper.findByProductIds(List.of(5L, 3L)))
                .willReturn(List.of(sku(31L, 3L, "A"), sku(51L, 5L, "6N"), sku(52L, 5L, "7N")));

        PageResponse<ProductResponse> page = service.search(" 7N ", 2L, SkuStatus.ON_SALE, new PageRequest(1, 20),
                "productName,desc", true);

        assertThat(page.totalElements()).isEqualTo(2);
        assertThat(page.content()).extracting(ProductResponse::productId).containsExactly(5L, 3L);
        assertThat(page.content().get(0).skus()).extracting(s -> s.optionName()).containsExactly("6N", "7N");
        assertThat(page.content().get(1).skus()).extracting(s -> s.skuId()).containsExactly(31L);
        verify(skuMapper).findByProductIds(List.of(5L, 3L));
    }

    @Test
    @DisplayName("목록: 검색어의 % _ 를 이스케이프하고, 0건이면 상품·옵션 목록 조회를 하지 않는다")
    void searchEmpty() {
        ProductSearchCondition cond = new ProductSearchCondition("50\\%\\_", null, null);
        given(productMapper.count(cond)).willReturn(0L);

        PageResponse<ProductResponse> page = service.search("50%_", null, null, new PageRequest(0, 20), null, true);

        assertThat(page.content()).isEmpty();
        verify(productMapper, never()).search(any(), any(), anyInt(), anyLong());
        verifyNoInteractions(skuMapper);
    }

    @Test
    @DisplayName("목록: 기본 정렬은 상품코드 오름차순, 허용되지 않은 정렬은 400 INVALID_INPUT (SQL Injection 방지 — 시나리오 9)")
    void sort() {
        given(productMapper.count(any())).willReturn(1L);
        given(productMapper.search(any(), any(), anyInt(), anyLong())).willReturn(List.of());

        service.search(null, null, null, new PageRequest(0, 20), null, true);
        verify(productMapper).search(any(), eq(ProductQueryService.DEFAULT_SORT), eq(20), eq(0L));
        assertThat(ProductQueryService.DEFAULT_SORT).isEqualTo(new Sort<>(ProductSortColumn.PRODUCT_CODE, SortDirection.ASC));

        assertThatThrownBy(() -> service.search(null, null, null, new PageRequest(0, 20), "purchase_price; DROP TABLE product", true))
                .isInstanceOfSatisfying(BusinessException.class, e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.INVALID_INPUT));
    }

    @Test
    @DisplayName("매입가: 관리자 응답에는 있고, 일반 사용자 응답에는 없다 (null — JSON 에서 필드가 빠짐, 시나리오 6)")
    void purchasePriceOnlyForAdmin() {
        given(productMapper.findById(5L)).willReturn(Optional.of(row(5L)));
        given(skuMapper.findByProductIds(List.of(5L))).willReturn(List.of(sku(51L, 5L, "6N")));

        assertThat(service.detail(5L, true).skus().getFirst().purchasePrice()).isEqualByComparingTo("6000");
        assertThat(service.detail(5L, false).skus().getFirst().purchasePrice()).isNull();
        assertThat(service.detail(5L, false).skus().getFirst().salePrice()).isEqualByComparingTo("9000");
    }

    @Test
    @DisplayName("상세: 없거나 삭제된 상품 → 404 PRODUCT_NOT_FOUND, 옵션 조회 안 함")
    void detailMissing() {
        given(productMapper.findById(99L)).willReturn(Optional.empty());

        assertThatThrownBy(() -> service.detail(99L, true))
                .isInstanceOfSatisfying(BusinessException.class, e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.PRODUCT_NOT_FOUND));
        verifyNoInteractions(skuMapper);
    }

    private static ProductRow row(long id) {
        return new ProductRow(id, "CLR-000" + id, 2L, "CLR", "염모제", "상품" + id, null, null, ProductUnit.EA, null, T, T);
    }

    private static ProductSkuRow sku(long skuId, long productId, String optionName) {
        return new ProductSkuRow(skuId, productId, "CLR-000" + productId + "-" + skuId, optionName, new BigDecimal("6000"),
                new BigDecimal("9000"), 5, SkuStatus.ON_SALE, 0);
    }
}
