package com.hairlounge.mirae.domain.sales.domain;

import com.hairlounge.mirae.global.error.BusinessException;
import com.hairlounge.mirae.global.error.ErrorCode;
import com.hairlounge.mirae.global.error.FieldErrorDetail;

import java.util.List;

/**
 * 매출 통계 묶음 기준 ({@code groupBy}) — T07-01 (설계: docs/menus/M07-dashboard.md 3장).
 *
 * <p>쿼리 파라미터는 소문자({@code day|product|customer})로 받는다. 허용 외 값은 400 — SQL 은 이 enum 별로 따로 있어
 * 사용자 입력이 SQL 에 들어가지 않는다 ({@code ${}} 금지).</p>
 */
public enum SalesStatisticsGroup {

    /** 판매일별 — 기간의 모든 날을 0 으로 채워 돌려준다 */
    DAY("day"),
    /** 상품별 — 옵션을 합산한 상품 단위, 매출 큰 순 상위 N (2026-12-08 사용자 결정) */
    PRODUCT("product"),
    /** 거래처별 — 매출 큰 순 상위 N */
    CUSTOMER("customer");

    private final String param;

    SalesStatisticsGroup(String param) {
        this.param = param;
    }

    public String param() {
        return param;
    }

    /**
     * 쿼리 파라미터 → 기준. 비어 있으면 {@link #DAY}.
     *
     * @throws BusinessException 400 {@code INVALID_INPUT} (field {@code groupBy}) — 허용 외 값
     */
    public static SalesStatisticsGroup parse(String value) {
        if (value == null || value.isBlank()) {
            return DAY;
        }
        for (SalesStatisticsGroup group : values()) {
            if (group.param.equals(value.strip())) {
                return group;
            }
        }
        throw new BusinessException(ErrorCode.INVALID_INPUT, null,
                List.of(new FieldErrorDetail("groupBy", "groupBy 는 day, product, customer 중 하나여야 합니다.")));
    }
}
