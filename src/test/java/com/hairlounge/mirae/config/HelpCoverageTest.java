package com.hairlounge.mirae.config;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 사용 설명서(도움말) 가드 — 새 메뉴를 만들면 설명서 절도 함께 쓰게 한다 (T10-01, 2026-12-11 사용자 지시
 * "신규 기능 개발이 되면 메뉴얼에도 기능의 설명 및 사용방법이 같이 추가").
 *
 * <table>
 *   <tr><th>검사</th><th>막는 것</th></tr>
 *   <tr><td>좌측 메뉴 키(layout.html {@code active == '…'})·화면이 쓰는 키({@code sidebar('…')}) 마다
 *           {@code templates/help/index.html} 에 같은 id 의 절과 목차 링크 — 설명서 화면 자신(help)도</td><td>설명서에 없는 메뉴 ("이 화면 사용법" 이 빈 곳으로 감)</td></tr>
 *   <tr><td>모든 절에 찾기용 핵심어({@code data-keywords}, 비어 있지 않음)</td><td>찾기에 걸리지 않는 절 (찾기는 제목·핵심어가 맞는 절만 보인다)</td></tr>
 *   <tr><td>설명서가 가리키는 흐름도(SVG)가 실제로 있음, 그림 폴더의 SVG 는 모두 쓰임</td><td>깨진 그림, 버려진 파일</td></tr>
 *   <tr><td>설명서 그림은 흐름도 SVG 만 (화면 그림은 HTML·CSS 모형 — 캡처 기능은 2026-12-11 사용자 결정으로 삭제)</td><td>없는 캡처 파일을 가리키는 깨진 그림</td></tr>
 *   <tr><td>목록 화면 그림의 검색 줄은 손으로 그리지 않고 그 화면의 검색 줄 조각({@code th:fragment="search"})을 불러옴</td><td>공통 검색 줄·화면이 바뀌었는데 설명서 그림은 예전 모양 (2026-12-11 사용자 지시)</td></tr>
 *   <tr><td>관리자 메뉴(admin-*) 절은 관리자 전용 블록 안</td><td>일반 사용자에게 관리자 설명 노출</td></tr>
 * </table>
 * 이 테스트를 끄거나 약하게 바꾸지 않는다 (하네스 원칙 10).
 */
class HelpCoverageTest {

    private static final Path TEMPLATES = Path.of("src/main/resources/templates");
    private static final Path LAYOUT = TEMPLATES.resolve("fragments/layout.html");
    private static final Path HELP = TEMPLATES.resolve("help/index.html");
    private static final Path IMAGES = Path.of("src/main/resources/static/images/help");

    private static final Pattern LAYOUT_KEY = Pattern.compile("\\$\\{active == '([a-z0-9-]+)'}");
    private static final Pattern SIDEBAR_CALL = Pattern.compile("sidebar\\('([a-z0-9-]+)'\\)");
    private static final Pattern IMAGE_REF = Pattern.compile("<img\\b[^>]*@\\{/images/help/([^}]+)}[^>]*>");
    private static final Pattern PARSER_COMMENT = Pattern.compile("<!--/\\*.*?\\*/-->", Pattern.DOTALL);
    private static final String ADMIN_BLOCK = "<th:block sec:authorize=\"hasRole('ADMIN')\">";

    private static String help;

    @BeforeAll
    static void load() throws IOException {
        // 파서 주석(설명)은 화면에 나가지 않으므로 검사에서 뺀다
        help = PARSER_COMMENT.matcher(Files.readString(HELP, StandardCharsets.UTF_8)).replaceAll("");
    }

    @Test
    @DisplayName("메뉴 키마다 설명서 절(id)과 목차 링크가 있다 — 좌측 메뉴와 모든 화면의 sidebar('키')")
    void everyMenuHasSection() throws IOException {
        Set<String> keys = menuKeys();
        assertThat(keys).as("메뉴 키를 찾지 못함 — 검사 정규식 확인").contains("dashboard", "sales", "admin-users", "help");

        List<String> missingSection = keys.stream()
                .filter(k -> !Pattern.compile("<section\\b[^>]*\\bclass=\"[^\"]*\\bhelp-section\\b[^\"]*\"[^>]*\\bid=\"" + k + "\"").matcher(help).find())
                .toList();
        List<String> missingToc = keys.stream().filter(k -> !help.contains("href=\"#" + k + "\"")).toList();

        assertThat(missingSection).as("templates/help/index.html 에 <section class=\"help-section …\" id=\"키\"> 절을 더하세요").isEmpty();
        assertThat(missingToc).as("설명서 목차(#help-toc)에 <a href=\"#키\"> 를 더하세요").isEmpty();
    }

    @Test
    @DisplayName("모든 절에 찾기용 핵심어(data-keywords)가 있다 — 찾기는 제목·핵심어가 맞는 절만 보여 준다")
    void everySectionHasKeywords() {
        Matcher m = Pattern.compile("<section\\b[^>]*\\bclass=\"[^\"]*\\bhelp-section\\b[^\"]*\"[^>]*>").matcher(help);
        List<String> missing = new java.util.ArrayList<>();
        int count = 0;
        while (m.find()) {
            count++;
            String tag = m.group();
            Matcher kw = Pattern.compile("\\bdata-keywords=\"([^\"]*)\"").matcher(tag);
            if (!kw.find() || kw.group(1).isBlank()) {
                missing.add(tag);
            }
        }
        assertThat(count).as("설명서 절을 찾지 못함 — 검사 정규식 확인").isGreaterThan(10);
        assertThat(missing).as("절에 data-keywords=\"그 화면에서 찾을 말, 쉼표로 구분\" 을 넣으세요").isEmpty();
    }

    @Test
    @DisplayName("설명서 그림은 흐름도 SVG 만 — 실제 파일이 있고, 그림 폴더의 SVG 는 모두 쓰인다")
    void onlyExistingSvgImages() throws IOException {
        Set<String> referencedSvg = new TreeSet<>();
        Matcher m = IMAGE_REF.matcher(help);
        while (m.find()) {
            String file = m.group(1);
            assertThat(file).as("설명서 그림은 흐름도 SVG 만 — 화면 그림은 HTML·CSS 모형(.mock)으로").endsWith(".svg");
            referencedSvg.add(file);
            assertThat(IMAGES.resolve(file)).as("그림 파일 " + file).exists();
        }
        Set<String> svgFiles = new TreeSet<>();
        try (Stream<Path> files = Files.list(IMAGES)) {
            files.map(p -> p.getFileName().toString()).filter(n -> n.endsWith(".svg")).forEach(svgFiles::add);
        }
        assertThat(referencedSvg).as("설명서에 흐름도가 하나도 없음").isNotEmpty();
        assertThat(svgFiles).as("쓰이지 않는 그림 파일 — 지우거나 설명서에 넣으세요").isEqualTo(referencedSvg);
    }

    @Test
    @DisplayName("목록 화면 그림의 검색 줄은 그 화면의 검색 줄 조각을 불러온다 — 손으로 그린 검색 줄(mock-search) 없음")
    void listMocksReuseScreenSearchBars() throws IOException {
        assertThat(help).as("손으로 그린 검색 줄 — <div class=\"mock-screen\" inert><form th:replace=\"~{화면 :: search}\"></form></div> 로 바꾸세요")
                .doesNotContain("mock-search");
        Matcher m = Pattern.compile("th:replace=\"~\\{([a-z/-]+) :: search}\"").matcher(help);
        Set<String> screens = new TreeSet<>();
        while (m.find()) {
            screens.add(m.group(1));
            String screen = Files.readString(TEMPLATES.resolve(m.group(1) + ".html"), StandardCharsets.UTF_8);
            assertThat(screen).as(m.group(1) + ".html 검색 줄에 th:fragment=\"search\" 가 있어야 설명서가 불러온다")
                    .containsPattern("<form\\b[^>]*\\bclass=\"toolbar[^\"]*\"[^>]*th:fragment=\"search\"");
        }
        assertThat(screens).as("설명서가 불러오는 검색 줄").containsExactlyInAnyOrder(
                "inventory/inventories", "product/products", "customer/customers", "receivable/receivables");
    }

    @Test
    @DisplayName("관리자 메뉴(admin-*) 절은 관리자 전용 블록 안에 있다")
    void adminSectionsAreAdminOnly() throws IOException {
        for (String key : menuKeys().stream().filter(k -> k.startsWith("admin-")).toList()) {
            int at = help.indexOf("id=\"" + key + "\"");
            int blockStart = help.lastIndexOf(ADMIN_BLOCK, at);
            int blockEnd = blockStart < 0 ? -1 : help.indexOf("</th:block>", blockStart);
            assertThat(blockStart).as(key + " 절 앞에 관리자 전용 블록이 없음").isNotNegative();
            assertThat(at).as(key + " 절이 관리자 전용 블록(" + ADMIN_BLOCK + " … </th:block>) 밖에 있음").isBetween(blockStart, blockEnd);
        }
    }

    /** 좌측 메뉴의 키 + 화면들이 sidebar('키') 로 넘기는 키 (도움말 자신 'help' 포함 — 설명서 화면의 "이 화면 사용법" 은 #help 로 간다) */
    private static Set<String> menuKeys() throws IOException {
        Set<String> keys = new TreeSet<>();
        collect(LAYOUT_KEY, Files.readString(LAYOUT, StandardCharsets.UTF_8), keys);
        try (Stream<Path> files = Files.walk(TEMPLATES)) {
            for (Path file : files.filter(p -> p.toString().endsWith(".html")).toList()) {
                collect(SIDEBAR_CALL, Files.readString(file, StandardCharsets.UTF_8), keys);
            }
        }
        return keys;
    }

    private static void collect(Pattern pattern, String text, Set<String> into) {
        Matcher m = pattern.matcher(text);
        while (m.find()) {
            into.add(m.group(1));
        }
    }
}
