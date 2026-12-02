package com.hairlounge.mirae.domain.auth.web;

import com.hairlounge.mirae.global.security.LoginUser;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

/**
 * 로그인 화면. (T01-04 — 원래 T01-06 범위였으나, 임시 개발 로그인을 없애는 T01-04 와 함께 제공 / 사용자 일괄 진행 지시 2026-12-01)
 *
 * <p>화면은 폼만 그리고, 로그인은 화면의 JS(static/js/auth/login.js)가 {@code POST /api/v1/auth/sessions} 를 호출해 처리한다.
 * (CLAUDE.md 5.4 — 화면은 골격, 데이터는 REST API)</p>
 */
@Controller
public class LoginPageController {

    /** 로그인 화면. 이미 로그인한 사용자는 대시보드로 보낸다. */
    @GetMapping("/login")
    public String loginPage(@AuthenticationPrincipal LoginUser loginUser) {
        if (loginUser != null) {
            return "redirect:/dashboard";
        }
        return "auth/login";
    }
}
