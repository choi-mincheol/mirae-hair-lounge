package com.hairlounge.mirae.domain.dashboard.service;

import com.hairlounge.mirae.domain.dashboard.dto.DashboardSummaryResponse;
import com.hairlounge.mirae.domain.inventory.service.InventoryQueryService;
import com.hairlounge.mirae.domain.sales.mapper.SalesSummaryRow;
import com.hairlounge.mirae.domain.sales.service.SalesStatisticsQueryService;
import com.hairlounge.mirae.domain.user.domain.UserStatus;
import com.hairlounge.mirae.domain.user.service.UserQueryService;
import com.hairlounge.mirae.global.common.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 대시보드 요약 — T07-01 (F-DSH-01·04, 설계: docs/menus/M07-dashboard.md).
 *
 * <p>대시보드는 자기 테이블이 없다. 각 도메인의 <b>서비스</b>로 숫자를 모은다 (다른 도메인 Mapper 를 직접 쓰지 않는다):
 * 매출·미확정 수 = {@link SalesStatisticsQueryService}, 재고 부족 수 = {@link InventoryQueryService} 의 "안전재고 미달" 검색 건수,
 * (관리자) 계정 수 = {@link UserQueryService} 의 상태·미접속 검색 건수. 건수만 필요하므로 한 행짜리 페이지로 조회해 총 건수를 쓴다
 * — 화면의 목록·필터와 같은 기준이 되어 카드를 눌러 가도 숫자가 같다.</p>
 */
@Service
@Transactional(readOnly = true)
public class DashboardQueryService {

    /** 미접속 점검 기준 일수 (ISMS A-12, 사용자 관리 화면의 미접속 필터와 같은 값) */
    static final int INACTIVE_DAYS = 90;

    /** 건수만 볼 때 쓰는 한 행짜리 페이지 */
    private static final PageRequest COUNT_ONLY = new PageRequest(0, 1);

    private final SalesStatisticsQueryService salesStatisticsQueryService;
    private final InventoryQueryService inventoryQueryService;
    private final UserQueryService userQueryService;

    public DashboardQueryService(SalesStatisticsQueryService salesStatisticsQueryService,
                                 InventoryQueryService inventoryQueryService, UserQueryService userQueryService) {
        this.salesStatisticsQueryService = salesStatisticsQueryService;
        this.inventoryQueryService = inventoryQueryService;
        this.userQueryService = userQueryService;
    }

    /**
     * 대시보드 요약.
     *
     * @param admin true 면 잠긴 계정·90일 미접속 계정 수를 함께 (일반 사용자는 계정 정보를 조회하지도 않는다)
     */
    public DashboardSummaryResponse summary(boolean admin) {
        SalesSummaryRow sales = salesStatisticsQueryService.summary();
        long lowStock = inventoryQueryService.search(null, null, true, COUNT_ONLY, null).totalElements();
        Long locked = null;
        Long inactive = null;
        if (admin) {
            locked = userQueryService.search(null, null, UserStatus.LOCKED, null, COUNT_ONLY, null).totalElements();
            inactive = userQueryService.search(null, null, UserStatus.ACTIVE, INACTIVE_DAYS, COUNT_ONLY, null).totalElements();
        }
        return new DashboardSummaryResponse(sales.baseDate(), sales.todaySales(), sales.todayCount(), sales.monthSales(),
                sales.monthCount(), sales.prevMonthSameDaySales(), sales.prevMonthSameDayCount(), sales.draftCount(),
                lowStock, locked, inactive);
    }
}
