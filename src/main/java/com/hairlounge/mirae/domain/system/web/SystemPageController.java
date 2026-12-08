package com.hairlounge.mirae.domain.system.web;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

/**
 * 시스템 관리 화면 (M09, 관리자 전용) — T08-02 감사 로그, T08-02b 접속기록. (설계: docs/menus/M09-system.md 1.2·1.3)
 *
 * <p>화면 골격만 그리고, 조회는 static/js/system/audit-logs.js(/api/v1/audit-logs)·login-histories.js(/api/v1/login-histories)가
 * REST API 로 처리한다. 권한은 URL 규칙({@code /admin/**} → ADMIN)에 더해 {@code @PreAuthorize} 로 한 번 더 막는다.</p>
 */
@Controller
@PreAuthorize("hasRole('ADMIN')")
public class SystemPageController {

    @GetMapping("/admin/audit-logs")
    public String auditLogsPage() {
        return "system/audit-logs";
    }

    @GetMapping("/admin/login-histories")
    public String loginHistoriesPage() {
        return "system/login-histories";
    }
}
