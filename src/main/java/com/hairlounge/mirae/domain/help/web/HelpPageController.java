package com.hairlounge.mirae.domain.help.web;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;
import org.springframework.core.io.support.ResourcePatternResolver;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;

import java.io.IOException;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 사용 설명서(도움말) 화면 — T10-01 (설계: docs/menus/M10-help.md).
 *
 * <p>설명서 내용은 템플릿 {@code templates/help/index.html} 에 직접 쓴다 (DB·API 없음 — 화면 하나가 원본, 인쇄하면 종이 설명서).
 * 메뉴마다 절이 있어야 하는 규칙은 {@code HelpCoverageTest} 가 빌드에서 검사한다.
 * 관리자 메뉴 절은 템플릿의 {@code sec:authorize} 가 관리자에게만 그린다. 로그인 사용자 누구나 볼 수 있다 (기존 URL 규칙).</p>
 *
 * <p><b>실제 화면 캡처</b>: 사용자가 {@code static/images/help/{메뉴 키}.png} (예: {@code sales.png}) 를 넣으면
 * 그 절의 "화면 그림"(HTML·CSS 로 단순하게 그린 모형) 대신 캡처를 보여 준다. 어떤 캡처가 있는지는 요청마다 확인해
 * 모델 {@code captures} (메뉴 키 집합)로 넘긴다 — 파일 수가 메뉴 수만큼이라 가볍다.</p>
 */
@Controller
public class HelpPageController {

    private static final Logger log = LoggerFactory.getLogger(HelpPageController.class);

    /** 캡처 파일 위치 — 정적 자원 {@code /images/help/*.png} (보안 설정에서 로그인 없이 읽을 수 있는 경로, 업무 데이터 없음) */
    static final String CAPTURE_PATTERN = "classpath*:static/images/help/*.png";

    /** 메뉴 키 모양만 받아들인다 (소문자·숫자·하이픈) — 다른 이름의 파일은 무시 */
    private static final Pattern CAPTURE_NAME = Pattern.compile("^([a-z0-9-]{1,40})\\.png$");

    private final ResourcePatternResolver resolver;

    public HelpPageController() {
        this(new PathMatchingResourcePatternResolver(HelpPageController.class.getClassLoader()));
    }

    /** 테스트에서 자원 위치를 바꿀 수 있게 */
    HelpPageController(ResourcePatternResolver resolver) {
        this.resolver = resolver;
    }

    /** 사용 설명서 화면. 다른 화면의 "이 화면 사용법" 링크는 {@code /help#{메뉴 키}} 로 바로 그 절을 연다. */
    @GetMapping("/help")
    public String help(Model model) {
        model.addAttribute("captures", captures());
        return "help/index";
    }

    /**
     * 캡처가 있는 메뉴 키 — 파일을 읽지 못하면 빈 집합(모든 절이 화면 그림으로 보임)으로 계속한다. 설명서 화면이 캡처 때문에 깨지지 않게.
     */
    Set<String> captures() {
        Set<String> keys = new TreeSet<>();
        try {
            for (Resource resource : resolver.getResources(CAPTURE_PATTERN)) {
                String name = resource.getFilename();
                Matcher m = name == null ? null : CAPTURE_NAME.matcher(name);
                if (m != null && m.matches()) {
                    keys.add(m.group(1));
                }
            }
        } catch (IOException e) {
            log.warn("도움말 화면 캡처 목록을 읽지 못했습니다 — 화면 그림으로 표시합니다: {}", e.getMessage());
        }
        return keys;
    }
}
