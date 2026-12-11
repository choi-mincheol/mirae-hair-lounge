package com.hairlounge.mirae.domain.sales.api;

import com.hairlounge.mirae.domain.sales.dto.RepurchaseReminderResponse;
import com.hairlounge.mirae.domain.sales.service.SalesStatisticsQueryService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 재구매 알림 API — "이번 주 연락할 미용실" (T09-03, 대시보드 카드, 설계: docs/menus/M07-dashboard.md 3.3).
 *
 * <p>판매 기록으로 계산하는 값이라 판매 도메인에 둔다 (매출 통계 API 와 같은 자리). 저장하는 데이터는 없다.
 * <b>권한</b>: 로그인 사용자 누구나 — 기본 "로그인 필요" 규칙 (SecurityConfig 변경 없음). 응답의 연락처는 매장 전화만.</p>
 */
@RestController
public class RepurchaseReminderApiController {

    private final SalesStatisticsQueryService queryService;

    public RepurchaseReminderApiController(SalesStatisticsQueryService queryService) {
        this.queryService = queryService;
    }

    /** 오늘 기준 재구매 알림 → 200 {@code {baseDate, fromDate, totalCount, content:[…최대 10곳]}} */
    @GetMapping("/api/v1/repurchase-reminders")
    public RepurchaseReminderResponse reminders() {
        return queryService.repurchaseReminders();
    }
}
