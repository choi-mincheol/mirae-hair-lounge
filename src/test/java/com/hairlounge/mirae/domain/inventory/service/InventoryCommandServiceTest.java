package com.hairlounge.mirae.domain.inventory.service;

import com.hairlounge.mirae.domain.inventory.mapper.InventoryMapper;
import com.hairlounge.mirae.domain.inventory.mapper.InventoryStock;
import com.hairlounge.mirae.global.error.BusinessException;
import com.hairlounge.mirae.global.error.ErrorCode;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

/**
 * {@link InventoryCommandService} 단위 테스트 — 옵션 재고 행 생성, 삭제 전 재고 확인(F-PRD-06). (T05-01)
 */
class InventoryCommandServiceTest {

    private final InventoryMapper mapper = mock(InventoryMapper.class);
    private final InventoryCommandService service = new InventoryCommandService(mapper);

    @Test
    @DisplayName("재고 행 생성: 옵션 ID·처리자로 수량 0 행을 만든다")
    void openStock() {
        service.openStock(70L, 1L);

        verify(mapper).insertInitial(70L, 1L);
    }

    @Test
    @DisplayName("재고 확인: 잠근 재고가 모두 0 이면 통과 / 확인할 옵션이 없으면 잠그지도 않는다")
    void noStockPasses() {
        given(mapper.lockBySkuIds(List.of(1L, 2L))).willReturn(List.of(new InventoryStock(1L, "A-01", 0), new InventoryStock(2L, "A-02", 0)));

        assertThatCode(() -> service.ensureNoStock(List.of(1L, 2L))).doesNotThrowAnyException();
        assertThatCode(() -> service.ensureNoStock(List.of())).doesNotThrowAnyException();
        verify(mapper).lockBySkuIds(List.of(1L, 2L));
        verify(mapper, never()).lockBySkuIds(List.of());
    }

    @Test
    @DisplayName("재고 확인: 재고가 남은 옵션이 있으면 409 PRODUCT_HAS_STOCK — 문구에 남은 옵션 코드·수량만 (0개 옵션은 빼고)")
    void stockRemainingRejected() {
        given(mapper.lockBySkuIds(List.of(1L, 2L, 3L))).willReturn(List.of(
                new InventoryStock(1L, "CLR-0001-01", 3), new InventoryStock(2L, "CLR-0001-02", 0), new InventoryStock(3L, "CLR-0001-03", 1)));

        assertThatThrownBy(() -> service.ensureNoStock(List.of(1L, 2L, 3L)))
                .isInstanceOfSatisfying(BusinessException.class, e -> {
                    org.assertj.core.api.Assertions.assertThat(e.getErrorCode()).isEqualTo(ErrorCode.PRODUCT_HAS_STOCK);
                    org.assertj.core.api.Assertions.assertThat(e.getMessage())
                            .contains("CLR-0001-01 3개, CLR-0001-03 1개")
                            .doesNotContain("CLR-0001-02");
                });
    }

    @Test
    @DisplayName("재고 확인: 남은 옵션이 5개를 넘으면 5개만 나열하고 \"외 N개 옵션\" 으로 줄인다")
    void longListShortened() {
        List<InventoryStock> stocks = new ArrayList<>();
        List<Long> ids = new ArrayList<>();
        for (long id = 1; id <= 7; id++) {
            stocks.add(new InventoryStock(id, "S-" + id, 1));
            ids.add(id);
        }
        given(mapper.lockBySkuIds(ids)).willReturn(stocks);

        assertThatThrownBy(() -> service.ensureNoStock(ids))
                .isInstanceOfSatisfying(BusinessException.class, e -> org.assertj.core.api.Assertions.assertThat(e.getMessage())
                        .contains("S-5 1개 외 2개 옵션")
                        .doesNotContain("S-6"));
        verify(mapper, never()).insertInitial(org.mockito.ArgumentMatchers.anyLong(), org.mockito.ArgumentMatchers.anyLong());
    }
}
