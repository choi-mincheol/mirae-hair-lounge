package com.hairlounge.mirae.domain.sales.service;

import com.hairlounge.mirae.domain.sales.dto.RepurchaseReminderItem;
import com.hairlounge.mirae.domain.sales.dto.RepurchaseReminderResponse;
import com.hairlounge.mirae.domain.sales.mapper.RepurchaseReminderRow;
import com.hairlounge.mirae.domain.sales.domain.SalesStatisticsGroup;
import com.hairlounge.mirae.domain.sales.dto.SalesStatisticsResponse;
import com.hairlounge.mirae.domain.sales.mapper.SalesStatisticsMapper;
import com.hairlounge.mirae.domain.sales.mapper.SalesSummaryRow;
import com.hairlounge.mirae.global.common.BusinessTime;
import com.hairlounge.mirae.global.error.BusinessException;
import com.hairlounge.mirae.global.error.ErrorCode;
import com.hairlounge.mirae.global.error.FieldErrorDetail;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDate;
import java.util.List;

/**
 * 매출 집계 조회 — T07-01 (F-DSH-01·02·03, 설계: docs/menus/M07-dashboard.md).
 *
 * <p>매출은 <b>확정 판매만, 판매일 기준</b>이다 (2026-12-08 사용자 결정 — 판매 목록의 확정 합계와 같은 숫자).
 * "오늘" 은 한국 날짜({@link BusinessTime}). 대시보드 요약은 대시보드 서비스가 이 서비스를 통해 가져간다
 * (다른 도메인이 판매 Mapper 를 직접 쓰지 않도록).</p>
 */
@Service
@Transactional(readOnly = true)
public class SalesStatisticsQueryService {

    /** 상품·거래처 상위 N 기본값 (대시보드 TOP 5) */
    static final int DEFAULT_LIMIT = 5;
    /** 상위 N 최대값 */
    static final int MAX_LIMIT = 100;
    /** 재구매 주기를 계산하는 판매 기간 (기준일부터 몇 달 전까지) — T09-03 */
    static final int REPURCHASE_MONTHS = 6;
    /** 예상일이 기준일 + 며칠 안인 거래처를 알릴지 ("이번 주") */
    static final int REPURCHASE_LOOKAHEAD_DAYS = 7;
    /** 대시보드에 보여 줄 최대 거래처 수 (전체 수는 따로 알려 준다) */
    static final int REPURCHASE_MAX_ITEMS = 10;

    private final SalesStatisticsMapper mapper;
    private final Clock clock;

    public SalesStatisticsQueryService(SalesStatisticsMapper mapper, Clock clock) {
        this.mapper = mapper;
        this.clock = clock;
    }

    /**
     * 대시보드 매출 요약 — 오늘, 이번 달(1일~오늘), 전월 같은 기간(전월 1일~전월 같은 날), 임시 저장 수.
     *
     * <p>전월에 같은 날이 없으면 전월 말일까지 (예: 3/31 → 2/1~2/28 — {@link LocalDate#minusMonths} 가 말일로 맞춤,
     * 2026-12-08 사용자 결정). 증감률은 화면이 계산한다 (전월이 0 이면 화면이 "비교 불가" 로).</p>
     */
    public SalesSummaryRow summary() {
        LocalDate today = BusinessTime.today(clock);
        LocalDate sameDayLastMonth = today.minusMonths(1);
        return mapper.summary(today, today.withDayOfMonth(1), sameDayLastMonth.withDayOfMonth(1), sameDayLastMonth);
    }

    /**
     * 매출 통계.
     *
     * @param from    시작 판매일 — to 와 함께 비우면 이번 달 1일
     * @param to      종료 판매일 — from 과 함께 비우면 오늘
     * @param groupBy {@code day}(기본, 0 채움) / {@code product} / {@code customer}
     * @param limit   상품·거래처 상위 N (기본 5, 1~100). 일별에는 쓰지 않는다
     * @throws BusinessException 400 {@code INVALID_INPUT} — 한쪽 날짜만 있음(field from/to), 시작일 &gt; 종료일, 기간 1년 초과,
     *                           허용 외 groupBy, limit 범위 밖
     */
    public List<SalesStatisticsResponse> statistics(LocalDate from, LocalDate to, String groupBy, Integer limit) {
        SalesStatisticsGroup group = SalesStatisticsGroup.parse(groupBy);
        int top = checkLimit(limit);
        if ((from == null) != (to == null)) {
            throw new BusinessException(ErrorCode.INVALID_INPUT, null,
                    List.of(new FieldErrorDetail(from == null ? "from" : "to", "시작일과 종료일을 함께 입력해 주세요.")));
        }
        LocalDate start = from;
        LocalDate end = to;
        if (start == null) {
            LocalDate today = BusinessTime.today(clock);
            start = today.withDayOfMonth(1);
            end = today;
        }
        SalesOrderQueryService.checkPeriod(start, end);

        return switch (group) {
            case DAY -> mapper.daily(start, end);
            case PRODUCT -> mapper.byProduct(start, end, top);
            case CUSTOMER -> mapper.byCustomer(start, end, top);
        };
    }

    /**
     * 재구매 알림 — "이번 주 연락할 미용실" (T09-03, 설계: docs/menus/M07-dashboard.md 3.3).
     *
     * <p>최근 6개월(기준일 6개월 전 ~ 기준일) 확정 판매로 거래처별 평균 구매 간격을 구하고, 다음 예상일이
     * 기준일 + 7일 이하인 거래처를 예상일 순으로 최대 10곳 돌려준다 (이미 지난 거래처 포함, 전체 수는 따로).
     * 구매일 2일 이상·거래중 거래처만, 마지막 구매 뒤 주문(임시 저장·확정)이 이미 있으면 제외 — 규칙은 SQL 주석.</p>
     */
    public RepurchaseReminderResponse repurchaseReminders() {
        LocalDate today = BusinessTime.today(clock);
        LocalDate from = today.minusMonths(REPURCHASE_MONTHS);
        List<RepurchaseReminderRow> rows = mapper.repurchaseCandidates(from, today, today.plusDays(REPURCHASE_LOOKAHEAD_DAYS));
        List<RepurchaseReminderItem> content = rows.stream()
                .limit(REPURCHASE_MAX_ITEMS)
                .map(row -> RepurchaseReminderItem.of(row, today))
                .toList();
        return new RepurchaseReminderResponse(today, from, rows.size(), content);
    }

    /** 상위 N — 없으면 5, 1~100 밖이면 400 */
    private static int checkLimit(Integer limit) {
        if (limit == null) {
            return DEFAULT_LIMIT;
        }
        if (limit < 1 || limit > MAX_LIMIT) {
            throw new BusinessException(ErrorCode.INVALID_INPUT, null,
                    List.of(new FieldErrorDetail("limit", "limit 는 1 ~ " + MAX_LIMIT + " 사이여야 합니다.")));
        }
        return limit;
    }
}
