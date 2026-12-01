package com.hairlounge.mirae.config;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 화면 템플릿·JS·CSS 보안 규칙 자동 검사. (T00-06, ISMS W-2 XSS · W-5 CSP · W-10 공급망)
 *
 * <p>규칙을 사람이 리뷰로만 지키면 언젠가 빠뜨린다. 그래서 빌드할 때 저장소의 모든 화면 파일을 검사해
 * 규칙을 어기면 <b>빌드를 실패</b>시킨다. 실패 메시지에 파일과 위반 내용을 적어 바로 고칠 수 있게 한다.</p>
 *
 * <table>
 *   <caption>검사 규칙</caption>
 *   <tr><th>대상</th><th>금지</th><th>이유</th></tr>
 *   <tr><td>templates/**.html</td><td>인라인 script, style 태그, style 속성, on* 이벤트 속성, javascript: 주소</td>
 *       <td>CSP(script-src/style-src 'self')에 막혀 동작하지 않고, XSS 공격 경로가 된다</td></tr>
 *   <tr><td>templates/**.html</td><td>th:utext</td><td>이스케이프 없이 출력 → XSS</td></tr>
 *   <tr><td>templates/**.html</td><td>외부(http/https, //) script·stylesheet</td><td>외부 CDN 공급망 위험, 오프라인 운영 불가</td></tr>
 *   <tr><td>static/js/**.js</td><td>innerHTML, outerHTML, insertAdjacentHTML, document.write, eval, new Function</td>
 *       <td>문자열을 HTML·코드로 해석 → XSS. 문구는 textContent 로 넣는다</td></tr>
 *   <tr><td>static/css/**.css</td><td>외부 주소(@import, url(http…))</td><td>외부 자원 로드 금지</td></tr>
 * </table>
 *
 * <p>주석(HTML·Thymeleaf·JS·CSS)은 검사에서 제외한다. 규칙을 설명하는 주석 문장 때문에 오탐이 나지 않게 하기 위함이다.</p>
 */
class TemplateSecurityRulesTest {

    // ===== 템플릿 규칙 =====
    private static final Map<String, Pattern> TEMPLATE_RULES = Map.of(
            "인라인 <script> (src 없는 script 태그)", Pattern.compile("<script\\b(?![^>]*\\bsrc\\s*=)[^>]*>", Pattern.CASE_INSENSITIVE),
            "<style> 태그", Pattern.compile("<style\\b", Pattern.CASE_INSENSITIVE),
            "style 속성 (th:style 포함)", Pattern.compile("[\\s:]style\\s*=", Pattern.CASE_INSENSITIVE),
            "on* 이벤트 속성 (onclick 등)", Pattern.compile("[\\s:]on[a-z]+\\s*=", Pattern.CASE_INSENSITIVE),
            "javascript: 주소", Pattern.compile("javascript\\s*:", Pattern.CASE_INSENSITIVE),
            "th:utext (이스케이프 없는 출력)", Pattern.compile("th:utext", Pattern.CASE_INSENSITIVE),
            "외부 script/stylesheet", Pattern.compile(
                    "<(script|link)\\b[^>]*\\b(src|href)\\s*=\\s*[\"'](https?:)?//", Pattern.CASE_INSENSITIVE));

    // ===== JS 규칙 =====
    private static final Map<String, Pattern> SCRIPT_RULES = Map.of(
            "innerHTML / outerHTML", Pattern.compile("\\.(inner|outer)HTML\\b"),
            "insertAdjacentHTML", Pattern.compile("insertAdjacentHTML"),
            "document.write", Pattern.compile("document\\.write"),
            "eval()", Pattern.compile("\\beval\\s*\\("),
            "new Function()", Pattern.compile("new\\s+Function\\s*\\("));

    // ===== CSS 규칙 =====
    private static final Map<String, Pattern> STYLE_RULES = Map.of(
            "외부 주소", Pattern.compile("(https?:)?//[a-z0-9.-]+\\.[a-z]{2,}", Pattern.CASE_INSENSITIVE));

    private static final Pattern HTML_COMMENT = Pattern.compile("<!--.*?-->", Pattern.DOTALL);
    private static final Pattern BLOCK_COMMENT = Pattern.compile("/\\*.*?\\*/", Pattern.DOTALL);
    private static final Pattern LINE_COMMENT = Pattern.compile("(?m)^\\s*//.*$");

    @Test
    @DisplayName("모든 템플릿은 인라인 스크립트·스타일, 이벤트 속성, th:utext, 외부 스크립트를 쓰지 않는다")
    void templatesFollowCspAndXssRules() throws IOException {
        List<String> violations = scan("classpath*:templates/**/*.html", TEMPLATE_RULES, HTML_COMMENT);
        assertThat(violations).as("템플릿 보안 규칙 위반").isEmpty();
    }

    @Test
    @DisplayName("모든 JS 는 innerHTML·eval 등 문자열을 HTML/코드로 해석하는 API 를 쓰지 않는다")
    void scriptsDoNotInterpretStringsAsHtmlOrCode() throws IOException {
        List<String> violations = scan("classpath*:static/js/**/*.js", SCRIPT_RULES, BLOCK_COMMENT, LINE_COMMENT);
        assertThat(violations).as("JS 보안 규칙 위반").isEmpty();
    }

    @Test
    @DisplayName("모든 CSS 는 외부 주소의 자원을 불러오지 않는다")
    void stylesDoNotLoadExternalResources() throws IOException {
        List<String> violations = scan("classpath*:static/css/**/*.css", STYLE_RULES, BLOCK_COMMENT);
        assertThat(violations).as("CSS 보안 규칙 위반").isEmpty();
    }

    @Test
    @DisplayName("검사 대상 파일이 실제로 존재한다 (경로가 틀려 아무것도 검사하지 않는 상황 방지)")
    void scanTargetsExist() throws IOException {
        assertThat(resources("classpath*:templates/**/*.html")).hasSizeGreaterThanOrEqualTo(4);
        assertThat(resources("classpath*:static/js/**/*.js")).hasSizeGreaterThanOrEqualTo(3);
        assertThat(resources("classpath*:static/css/**/*.css")).isNotEmpty();
    }

    @Test
    @DisplayName("검사 규칙 자체가 위반을 잡아낸다 (규칙이 고장 나 항상 통과하는 상황 방지)")
    void rulesDetectViolations() {
        assertThat(violationsIn("<div style=\"color:red\">", TEMPLATE_RULES, HTML_COMMENT)).isNotEmpty();
        assertThat(violationsIn("<div th:style=\"${s}\">", TEMPLATE_RULES, HTML_COMMENT)).isNotEmpty();
        assertThat(violationsIn("<script>alert(1)</script>", TEMPLATE_RULES, HTML_COMMENT)).isNotEmpty();
        assertThat(violationsIn("<style>p{}</style>", TEMPLATE_RULES, HTML_COMMENT)).isNotEmpty();
        assertThat(violationsIn("<button onclick=\"go()\">", TEMPLATE_RULES, HTML_COMMENT)).isNotEmpty();
        assertThat(violationsIn("<a href=\"javascript:go()\">", TEMPLATE_RULES, HTML_COMMENT)).isNotEmpty();
        assertThat(violationsIn("<p th:utext=\"${x}\">", TEMPLATE_RULES, HTML_COMMENT)).isNotEmpty();
        assertThat(violationsIn("<script src=\"https://cdn.example.com/x.js\"></script>", TEMPLATE_RULES, HTML_COMMENT)).isNotEmpty();
        assertThat(violationsIn("<link rel=\"stylesheet\" href=\"//cdn.example.com/x.css\">", TEMPLATE_RULES, HTML_COMMENT)).isNotEmpty();
        assertThat(violationsIn("el.innerHTML = text;", SCRIPT_RULES, BLOCK_COMMENT, LINE_COMMENT)).isNotEmpty();
        assertThat(violationsIn("eval(code);", SCRIPT_RULES, BLOCK_COMMENT, LINE_COMMENT)).isNotEmpty();
        assertThat(violationsIn("@import url(https://fonts.example.com/a.css);", STYLE_RULES, BLOCK_COMMENT)).isNotEmpty();

        // 허용되는 형태는 위반이 아니다 (오탐 방지)
        assertThat(violationsIn("<script th:src=\"@{/js/a.js}\" src=\"/js/a.js\" defer></script>", TEMPLATE_RULES, HTML_COMMENT)).isEmpty();
        assertThat(violationsIn("<!--/* 인라인 <script>·<style>·style=\"…\"·onclick 금지 */--><p th:text=\"${x}\">", TEMPLATE_RULES, HTML_COMMENT)).isEmpty();
        assertThat(violationsIn("/* innerHTML 금지 */ el.textContent = text;", SCRIPT_RULES, BLOCK_COMMENT, LINE_COMMENT)).isEmpty();
    }

    // ===== 검사 도구 =====

    private static Resource[] resources(String pattern) throws IOException {
        return new PathMatchingResourcePatternResolver().getResources(pattern);
    }

    /** 패턴에 맞는 모든 파일을 검사해 "파일: 규칙 → 위반 문자열" 목록을 만든다. */
    private static List<String> scan(String pattern, Map<String, Pattern> rules, Pattern... comments) throws IOException {
        List<String> violations = new ArrayList<>();
        for (Resource resource : resources(pattern)) {
            String text = resource.getContentAsString(StandardCharsets.UTF_8);
            violationsIn(text, rules, comments)
                    .forEach(violation -> violations.add(resource.getFilename() + ": " + violation));
        }
        return violations;
    }

    /** 주석을 지운 뒤 각 규칙에 걸리는 부분을 찾는다. */
    private static List<String> violationsIn(String text, Map<String, Pattern> rules, Pattern... comments) {
        String code = text;
        for (Pattern comment : comments) {
            code = comment.matcher(code).replaceAll(" ");
        }
        List<String> found = new ArrayList<>();
        for (Map.Entry<String, Pattern> rule : rules.entrySet()) {
            Matcher matcher = rule.getValue().matcher(code);
            while (matcher.find()) {
                found.add(rule.getKey() + " → " + matcher.group());
            }
        }
        return found;
    }
}
