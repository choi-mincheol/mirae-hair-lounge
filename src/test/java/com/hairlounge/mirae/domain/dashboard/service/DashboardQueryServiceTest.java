package com.hairlounge.mirae.domain.dashboard.service;

import com.hairlounge.mirae.domain.dashboard.dto.DashboardSummaryResponse;
import com.hairlounge.mirae.domain.inventory.service.InventoryQueryService;
import com.hairlounge.mirae.domain.sales.mapper.SalesSummaryRow;
import com.hairlounge.mirae.domain.sales.service.SalesStatisticsQueryService;
import com.hairlounge.mirae.domain.user.domain.UserStatus;
import com.hairlounge.mirae.domain.user.service.UserQueryService;
import com.hairlounge.mirae.global.common.PageRequest;
import com.hairlounge.mirae.global.common.PageResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;

/**
 * {@link DashboardQueryService} 단위 테스트 — 도메인 서비스의 숫자를 모으는지, 재고 부족·계정 수 기준, 관리자 칸. (T07-01)
 */
class DashboardQueryServiceTest {

    private static final PageRequest COUNT_ONLY = new PageRequest(0, 1);

    private final SalesStatisticsQueryService sales = mock(SalesStatisticsQueryService.class);
    private final InventoryQueryService inventory = mock(InventoryQueryService.class);
    private final UserQueryService users = mock(UserQueryService.class);
    private final DashboardQueryService service = new DashboardQueryService(sales, inventory, users);

    @BeforeEach
    void setUp() {
        given(sales.summary()).willReturn(new SalesSummaryRow(LocalDate.of(2026, 12, 8), new BigDecimal("110000"), 2,
                new BigDecimal("880000"), 9, new BigDecimal("660000"), 7, 3));
        // 재고 부족 = 재고 화면 "안전재고 미달" 필터(belowSafety=true)의 총 건수
        given(inventory.search(isNull(), isNull(), eq(true), eq(COUNT_ONLY), isNull()))
                .willReturn(PageResponse.of(List.of(), COUNT_ONLY, 4));
    }

    @Test
    @DisplayName("일반 사용자: 매출 요약 + 재고 부족 수, 관리자 칸은 null 이고 사용자 정보는 조회하지도 않는다")
    void user() {
        DashboardSummaryResponse r = service.summary(false);

        assertThat(r.baseDate()).isEqualTo(LocalDate.of(2026, 12, 8));
        assertThat(r.todaySales()).isEqualByComparingTo("110000");
        assertThat(r.todayCount()).isEqualTo(2);
        assertThat(r.monthSales()).isEqualByComparingTo("880000");
        assertThat(r.monthCount()).isEqualTo(9);
        assertThat(r.prevMonthSameDaySales()).isEqualByComparingTo("660000");
        assertThat(r.prevMonthSameDayCount()).isEqualTo(7);
        assertThat(r.draftCount()).isEqualTo(3);
        assertThat(r.lowStockCount()).isEqualTo(4);
        assertThat(r.lockedUserCount()).isNull();
        assertThat(r.inactiveUserCount()).isNull();
        verifyNoInteractions(users);
    }

    @Test
    @DisplayName("관리자: 잠긴 계정 = 상태 LOCKED 건수, 90일 미접속 = 상태 ACTIVE + 미접속 90일 건수")
    void admin() {
        given(users.search(isNull(), isNull(), eq(UserStatus.LOCKED), isNull(), eq(COUNT_ONLY), isNull()))
                .willReturn(PageResponse.of(List.of(), COUNT_ONLY, 1));
        given(users.search(isNull(), isNull(), eq(UserStatus.ACTIVE), eq(90), eq(COUNT_ONLY), isNull()))
                .willReturn(PageResponse.of(List.of(), COUNT_ONLY, 2));

        DashboardSummaryResponse r = service.summary(true);

        assertThat(r.lockedUserCount()).isEqualTo(1L);
        assertThat(r.inactiveUserCount()).isEqualTo(2L);
        assertThat(r.lowStockCount()).isEqualTo(4);
    }
}
