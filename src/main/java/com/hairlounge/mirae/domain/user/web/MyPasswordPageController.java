package com.hairlounge.mirae.domain.user.web;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

/**
 * 비밀번호 변경 화면. (T01-06 — F-AUTH-05·06, 설계: docs/menus/M01-auth.md 1장)
 *
 * <p>화면은 폼 골격만 그리고, 규칙 실시간 표시·제출은 static/js/user/password.js 가 REST API 로 처리한다.</p>
 */
@Controller
public class MyPasswordPageController {

    @GetMapping("/my/password")
    public String passwordPage() {
        return "user/password";
    }
}
