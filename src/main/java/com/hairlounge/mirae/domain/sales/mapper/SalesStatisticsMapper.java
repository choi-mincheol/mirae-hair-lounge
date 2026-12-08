package com.hairlounge.mirae.domain.sales.mapper;

import com.hairlounge.mirae.domain.sales.dto.SalesStatisticsResponse;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.time.LocalDate;
import java.util.List;

/**
 * 매출 집계 SQL (mapper/sales/SalesStatisticsMapper.xml) — T07-01 대시보드 요약·매출 통계.
 * 모두 확정(CONFIRMED) 판매만, 판매일(order_date) 기준이다.
 */
@Mapper
public interface SalesStatisticsMapper {

    /**
     * 대시보드 매출 요약 (오늘·이번 달·전월 같은 기간 + 임시 저장 수) — 한 번의 조회로.
     *
     * @param today          기준일 (한국 날짜)
     * @param monthStart     이번 달 1일
     * @param prevMonthStart 전월 1일
     * @param prevMonthEnd   전월 같은 날 (그날이 없으면 전월 말일)
     */
    SalesSummaryRow summary(@Param("today") LocalDate today, @Param("monthStart") LocalDate monthStart,
                            @Param("prevMonthStart") LocalDate prevMonthStart, @Param("prevMonthEnd") LocalDate prevMonthEnd);

    /** 일별 매출 — from ~ to 의 모든 날 (판매 없는 날은 0), 날짜 오름차순 */
    List<SalesStatisticsResponse> daily(@Param("from") LocalDate from, @Param("to") LocalDate to);

    /** 상품별 매출 상위 limit 개 (옵션 합산, 삭제된 상품 포함 — 그때 판 것이므로) */
    List<SalesStatisticsResponse> byProduct(@Param("from") LocalDate from, @Param("to") LocalDate to, @Param("limit") int limit);

    /** 거래처별 매출 상위 limit 개 */
    List<SalesStatisticsResponse> byCustomer(@Param("from") LocalDate from, @Param("to") LocalDate to, @Param("limit") int limit);
}
