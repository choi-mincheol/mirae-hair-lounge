package com.hairlounge.mirae.domain.dashboard.web;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

/**
 * 대시보드 화면 컨트롤러. (T00-06 골격, T07-02 내용 — docs/menus/M07-dashboard.md)
 *
 * <p>화면은 Thymeleaf 로 골격만 그리고, 숫자·차트·목록은 화면의 JS(static/js/dashboard/index.js)가 REST API
 * (대시보드 요약·매출 통계·재고 부족·서버 상태)로 조회한다. (CLAUDE.md 5.4) 그래서 이 컨트롤러는 뷰 이름만 돌려준다.
 * 관리자 계정 점검 칸은 템플릿의 {@code sec:authorize} 가 관리자에게만 그린다.</p>
 */
@Controller
public class DashboardController {

    /**
     * 처음 화면({@code /})은 대시보드로 보낸다.
     * 오류 페이지의 "처음 화면으로" 링크도 이 주소를 쓴다.
     */
    @GetMapping("/")
    public String root() {
        return "redirect:/dashboard";
    }

    /** 로그인 후 첫 화면. */
    @GetMapping("/dashboard")
    public String dashboard() {
        return "dashboard/index";
    }
}
