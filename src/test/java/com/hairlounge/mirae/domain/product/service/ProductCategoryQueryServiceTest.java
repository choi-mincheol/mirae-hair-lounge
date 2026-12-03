package com.hairlounge.mirae.domain.product.service;

import com.hairlounge.mirae.domain.product.dto.ProductCategoryResponse;
import com.hairlounge.mirae.domain.product.mapper.ProductCategoryMapper;
import com.hairlounge.mirae.global.error.BusinessException;
import com.hairlounge.mirae.global.error.ErrorCode;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;

/**
 * {@link ProductCategoryQueryService} 단위 테스트. (T03-01 — Mapper 는 Mock)
 */
class ProductCategoryQueryServiceTest {

    private static final OffsetDateTime T = OffsetDateTime.of(2026, 12, 3, 10, 0, 0, 0, ZoneOffset.UTC);

    private final ProductCategoryMapper mapper = mock(ProductCategoryMapper.class);
    private final ProductCategoryQueryService service = new ProductCategoryQueryService(mapper);

    @Test
    @DisplayName("목록: 사용 중만/전체 조건을 그대로 넘기고 Mapper 결과를 그대로 돌려준다")
    void list() {
        ProductCategoryResponse prm = new ProductCategoryResponse(1L, "PRM", "파마약", 10, true, 3, T, T);
        given(mapper.findAll(true)).willReturn(List.of(prm));
        given(mapper.findAll(false)).willReturn(List.of());

        assertThat(service.list(true)).containsExactly(prm);
        assertThat(service.list(false)).isEmpty();
    }

    @Test
    @DisplayName("상세: 있으면 돌려주고, 없으면 404 CATEGORY_NOT_FOUND")
    void detail() {
        ProductCategoryResponse clr = new ProductCategoryResponse(2L, "CLR", "염모제", 20, true, 0, T, T);
        given(mapper.findById(2L)).willReturn(Optional.of(clr));
        given(mapper.findById(99L)).willReturn(Optional.empty());

        assertThat(service.detail(2L)).isEqualTo(clr);
        assertThatThrownBy(() -> service.detail(99L))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode").isEqualTo(ErrorCode.CATEGORY_NOT_FOUND);
    }
}
