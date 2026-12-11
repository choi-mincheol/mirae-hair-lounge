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

    /**
     * 재구매 예상일이 {@code until} 이전인 거래처 (T09-03). 기간 from ~ today 의 확정 판매로 계산한다.
     * 구매일 2일 이상, 거래중(ACTIVE)·삭제 안 된 거래처, 마지막 구매일 뒤에 임시 저장·확정 판매가 이미 있는 거래처는 제외.
     * 예상일 이른 순 (같으면 거래처 코드 순).
     *
     * @param from  판매 기간 시작 (포함)
     * @param today 기준일 — 판매 기간 끝 (포함)
     * @param until 예상일이 이 날 이하인 거래처만 (기준일 + 7일)
     */
    List<RepurchaseReminderRow> repurchaseCandidates(@Param("from") LocalDate from, @Param("today") LocalDate today,
                                                     @Param("until") LocalDate until);
}
