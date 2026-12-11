package com.hairlounge.mirae.domain.help.web;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

/**
 * 사용 설명서(도움말) 화면 — T10-01 (설계: docs/menus/M10-help.md).
 *
 * <p>설명서 내용은 템플릿 {@code templates/help/index.html} 에 직접 쓴다 (DB·API 없음 — 화면 하나가 원본, 인쇄하면 종이 설명서).
 * 메뉴마다 절이 있어야 하는 규칙은 {@code HelpCoverageTest} 가 빌드에서 검사한다.
 * 관리자 메뉴 절은 템플릿의 {@code sec:authorize} 가 관리자에게만 그린다. 로그인 사용자 누구나 볼 수 있다 (기존 URL 규칙).</p>
 *
 * <p>화면 그림은 HTML·CSS 로 단순하게 그린 모형(.mock)만 쓴다 — 실제 화면 캡처로 바꾸는 기능은 2026-12-11 사용자 결정으로 삭제.</p>
 */
@Controller
public class HelpPageController {

    /** 사용 설명서 화면. 다른 화면의 "이 화면 사용법" 링크는 {@code /help#{메뉴 키}} 로 바로 그 절을 연다. */
    @GetMapping("/help")
    public String help() {
        return "help/index";
    }
}
