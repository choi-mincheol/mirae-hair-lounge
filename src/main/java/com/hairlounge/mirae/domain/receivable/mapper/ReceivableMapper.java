package com.hairlounge.mirae.domain.receivable.mapper;

import com.hairlounge.mirae.domain.receivable.domain.ReceivableSortColumn;
import com.hairlounge.mirae.domain.receivable.dto.ReceivableResponse;
import com.hairlounge.mirae.global.common.Sort;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

/**
 * 거래처별 미수금 집계 SQL — T09-01 (설계: docs/menus/M08-receivable.md 2장). XML: mapper/receivable/ReceivableMapper.xml
 *
 * <p>자기 테이블 없이 판매(sales_order)·수금(receipt)·거래처(customer)를 읽어 계산한다:
 * 잔액 = 기준일까지의 확정 판매 합계 - 기준일까지의 수금 합계. 판매나 수금이 한 번이라도 있는 거래처만 나온다.</p>
 */
@Mapper
public interface ReceivableMapper {

    /** 조건에 맞는 거래처 한 페이지 */
    List<ReceivableResponse> search(@Param("cond") ReceivableSearchCondition condition,
                                    @Param("sort") Sort<ReceivableSortColumn> sort,
                                    @Param("limit") int limit, @Param("offset") long offset);

    /** 조건에 맞는 거래처 수 */
    long count(@Param("cond") ReceivableSearchCondition condition);

    /** 조건 전체의 판매·수금·잔액 합계 (없으면 0) */
    ReceivableTotals totals(@Param("cond") ReceivableSearchCondition condition);
}
