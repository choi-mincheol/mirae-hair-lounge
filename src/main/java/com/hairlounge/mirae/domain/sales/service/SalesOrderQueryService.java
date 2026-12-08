package com.hairlounge.mirae.domain.sales.service;

import com.hairlounge.mirae.domain.sales.domain.SalesOrderSortColumn;
import com.hairlounge.mirae.domain.sales.domain.SalesOrderStatus;
import com.hairlounge.mirae.domain.sales.dto.SalesOrderPageResponse;
import com.hairlounge.mirae.domain.sales.dto.SalesOrderResponse;
import com.hairlounge.mirae.domain.sales.dto.SalesOrderSummaryResponse;
import com.hairlounge.mirae.domain.sales.mapper.SalesOrderDetailRow;
import com.hairlounge.mirae.domain.sales.mapper.SalesOrderMapper;
import com.hairlounge.mirae.domain.sales.mapper.SalesOrderSearchCondition;
import com.hairlounge.mirae.global.common.LikePattern;
import com.hairlounge.mirae.global.common.PageRequest;
import com.hairlounge.mirae.global.common.PageResponse;
import com.hairlounge.mirae.global.common.Sort;
import com.hairlounge.mirae.global.common.SortDirection;
import com.hairlounge.mirae.global.error.BusinessException;
import com.hairlounge.mirae.global.error.ErrorCode;
import com.hairlounge.mirae.global.error.FieldErrorDetail;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.List;

/**
 * 판매 목록·상세 조회. (T06-02 — F-SAL-02·03, 설계: docs/menus/M05-sales.md 3·4장)
 *
 * <p>목록은 공통 페이지 응답에 조건 전체의 확정·임시 저장 합계를 더해 돌려준다 (F-SAL-02 "합계 금액 표시").
 * 판매일은 DATE(한국 날짜)라 시간대 변환 없이 그대로 비교한다. 기본 기간(이번 달)은 화면(T06-04)이 정해 보낸다.</p>
 *
 * <p>거래처별 판매 이력은 별도 API 없이 {@code customerId} 조건으로 조회한다 (2026-12-08 사용자 결정).</p>
 */
@Service
@Transactional(readOnly = true)
public class SalesOrderQueryService {

    /** 기본 정렬: 판매일 최신순 (같은 날은 최근 등록 먼저) */
    static final Sort<SalesOrderSortColumn> DEFAULT_SORT = new Sort<>(SalesOrderSortColumn.ORDER_DATE, SortDirection.DESC);

    private final SalesOrderMapper orderMapper;

    public SalesOrderQueryService(SalesOrderMapper orderMapper) {
        this.orderMapper = orderMapper;
    }

    /**
     * 판매를 검색한다.
     *
     * @param keyword    판매번호·상호·거래처 코드 부분 일치 (공백뿐이면 무시)
     * @param customerId 거래처 하나만 (거래처별 판매 이력)
     * @param status     상태 하나만
     * @param from       판매일 시작 (포함, 없으면 처음부터)
     * @param to         판매일 끝 (포함, 없으면 끝까지)
     * @param sort       {@code orderDate|orderNo|totalAmount[,asc|desc]} — 허용 외 400, 기본 판매일 내림차순
     * @throws BusinessException 400 {@code INVALID_INPUT} — 시작일이 종료일보다 늦음 / 기간 1년 초과 (둘 다 줬을 때)
     */
    public SalesOrderPageResponse search(String keyword, Long customerId, SalesOrderStatus status, LocalDate from, LocalDate to,
                                         PageRequest page, String sort) {
        checkPeriod(from, to);
        Sort<SalesOrderSortColumn> order = Sort.parse(sort, SalesOrderSortColumn.class, DEFAULT_SORT);
        SalesOrderSearchCondition condition = new SalesOrderSearchCondition(LikePattern.escape(keyword), customerId, status, from, to);

        long total = orderMapper.count(condition);
        List<SalesOrderSummaryResponse> content = total == 0 ? List.of()
                : orderMapper.search(condition, order, page.size(), page.offset());
        return SalesOrderPageResponse.of(PageResponse.of(content, page, total), orderMapper.totals(condition));
    }

    /**
     * 판매 상세 (품목 포함).
     *
     * @throws BusinessException 404 {@code SALES_ORDER_NOT_FOUND}
     */
    public SalesOrderResponse detail(long orderId) {
        SalesOrderDetailRow row = orderMapper.findDetail(orderId)
                .orElseThrow(() -> new BusinessException(ErrorCode.SALES_ORDER_NOT_FOUND));
        return SalesOrderResponse.of(row, orderMapper.findItems(orderId));
    }

    /**
     * 이 거래처의 판매가 한 건이라도 있는가 — 상태 무관 (거래처 삭제 전 확인, 거래처 서비스가 호출).
     */
    public boolean existsByCustomer(long customerId) {
        return orderMapper.existsByCustomer(customerId);
    }

    /** 시작일 ≤ 종료일, 기간 최대 1년 (재고 이력 조회와 같은 규칙) — 매출 통계(SalesStatisticsQueryService)도 같은 규칙을 쓴다 */
    static void checkPeriod(LocalDate from, LocalDate to) {
        if (from == null || to == null) {
            return;
        }
        if (from.isAfter(to)) {
            throw new BusinessException(ErrorCode.INVALID_INPUT, null,
                    List.of(new FieldErrorDetail("from", "시작일은 종료일보다 늦을 수 없습니다.")));
        }
        if (to.isAfter(from.plusYears(1))) {
            throw new BusinessException(ErrorCode.INVALID_INPUT, null,
                    List.of(new FieldErrorDetail("to", "조회 기간은 최대 1년입니다.")));
        }
    }
}
