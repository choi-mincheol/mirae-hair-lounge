package com.hairlounge.mirae.domain.sales.api;

import com.hairlounge.mirae.domain.sales.dto.SalesStatisticsResponse;
import com.hairlounge.mirae.domain.sales.service.SalesStatisticsQueryService;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.List;

/**
 * 매출 통계 API — T07-01 (F-DSH-02·03, 명세: docs/menus/M07-dashboard.md 3장, docs/04-api-spec.md).
 *
 * <p>권한: 로그인 사용자 (SecurityConfig 의 "그 밖의 API 는 로그인" — 판매 목록 합계처럼 매출은 일반 사용자도 본다).
 * 입력 검사(기간·묶음 기준·상위 N)는 서비스가 한다.</p>
 */
@RestController
@RequestMapping("/api/v1/sales-statistics")
public class SalesStatisticsApiController {

    private final SalesStatisticsQueryService queryService;

    public SalesStatisticsApiController(SalesStatisticsQueryService queryService) {
        this.queryService = queryService;
    }

    /**
     * 매출 통계 → 200 {@code [{key, label, amount, count}]} / 400 기간·groupBy·limit 오류.
     *
     * @param from    시작 판매일 (yyyy-MM-dd) — to 와 함께 비우면 이번 달 1일 ~ 오늘
     * @param groupBy {@code day}(기본) / {@code product} / {@code customer}
     * @param limit   상품·거래처 상위 N (기본 5, 최대 100)
     */
    @GetMapping
    public List<SalesStatisticsResponse> statistics(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(required = false) String groupBy,
            @RequestParam(required = false) Integer limit) {
        return queryService.statistics(from, to, groupBy, limit);
    }
}
