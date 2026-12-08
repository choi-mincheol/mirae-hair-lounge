package com.hairlounge.mirae.domain.dashboard.api;

import com.hairlounge.mirae.domain.dashboard.dto.DashboardSummaryResponse;
import com.hairlounge.mirae.domain.dashboard.service.DashboardQueryService;
import com.hairlounge.mirae.domain.user.domain.UserRole;
import com.hairlounge.mirae.global.security.LoginUser;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 대시보드 요약 API — T07-01 (명세: docs/menus/M07-dashboard.md 3장, docs/04-api-spec.md).
 *
 * <p>권한: 로그인 사용자 (SecurityConfig 변경 없음). 관리자 할 일 칸은 서비스가 역할로 판단해 관리자에게만 담는다.</p>
 */
@RestController
@RequestMapping("/api/v1/dashboard-summaries")
public class DashboardApiController {

    private final DashboardQueryService queryService;

    public DashboardApiController(DashboardQueryService queryService) {
        this.queryService = queryService;
    }

    /** 오늘 기준 요약 → 200 */
    @GetMapping("/current")
    public DashboardSummaryResponse current(@AuthenticationPrincipal LoginUser actor) {
        return queryService.summary(actor.role() == UserRole.ADMIN);
    }
}
