package com.hairlounge.mirae.domain.user.web;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

/**
 * 사용자 관리 화면 (관리자 전용). (T02-03 — F-USER-01~05, 설계: docs/menus/M02-user.md 1장)
 *
 * <p>화면 골격만 그리고, 목록·등록·수정·초기화는 static/js/user/admin-users.js 가 REST API(/api/v1/users)로 처리한다.
 * 권한은 URL 규칙({@code /admin/**} → ADMIN)에 더해 {@code @PreAuthorize} 로 한 번 더 막는다.</p>
 */
@Controller
@PreAuthorize("hasRole('ADMIN')")
public class UserAdminPageController {

    @GetMapping("/admin/users")
    public String usersPage() {
        return "user/admin-users";
    }
}
