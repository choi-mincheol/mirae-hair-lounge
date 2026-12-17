package com.hairlounge.mirae.config;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 목록 화면 공통 부품 가드 — T10-02 (계획: docs/11-common-parts-plan.md 3장).
 * 쪽 넘기기 줄·[조회]·[초기화]·[이전]/[다음] 동작이 화면마다 다시 복사되지 않게 한다
 * (2026-12-11 사용자 지시 "공통으로 사용할 수 있을 만한 걸 뽑아서 공통으로 — 한 번 작업으로 수정되게").
 *
 * <table>
 *   <tr><th>검사</th><th>막는 것</th></tr>
 *   <tr><td>화면 템플릿에 쪽 넘기기 버튼·안내({@code page-prev}·{@code page-next}·{@code page-info}) 직접 작성 금지</td>
 *       <td>마크업이 10개 화면에 복사돼 한 곳만 고치고 나머지를 빠뜨림 — 공통 조각 {@code fragments/list :: pagination} 만</td></tr>
 *   <tr><td>쪽 넘기기 조각을 쓰는 화면의 스크립트는 {@code listPage.attach(} 로 연결, 표는 {@code aria-describedby="page-info"}</td>
 *       <td>조각만 넣고 연결을 빠뜨려 버튼이 동작하지 않음, 화면 낭독기가 쪽 안내를 못 읽음</td></tr>
 *   <tr><td>화면 JS 에 {@code function renderPagination}·쪽 넘기기 버튼 직접 연결 금지</td>
 *       <td>공통 동작(빈 마지막 쪽 → 앞 쪽 등)을 비켜 가는 화면별 사본이 되살아남</td></tr>
 *   <tr><td>공통 스크립트 조각({@code layout :: scripts})이 {@code list-page.js} 를 싣는다</td>
 *       <td>화면 스크립트가 {@code window.listPage} 없이 실행돼 목록 화면 전체가 멈춤</td></tr>
 * </table>
 * 이 테스트를 끄거나 약하게 바꾸지 않는다. 새 목록 화면은 {@code .claude/project/03-common-parts.md} 6절대로 공통 부품을 연결한다.
 */
class ListPageGuardTest {

    private static final Path TEMPLATES = Path.of("src/main/resources/templates");
    private static final Path SCRIPTS = Path.of("src/main/resources/static/js");
    private static final Path COMMON_SCRIPT = SCRIPTS.resolve("common/list-page.js");
    private static final String PAGINATION_FRAGMENT = "~{fragments/list :: pagination}";
    /** 지금 쪽 넘기기가 있는 목록 화면 수 (T10-02 시점 10개) — 줄어들면 검사 정규식·조각 이름이 바뀐 것 */
    private static final int MIN_LIST_SCREENS = 10;

    /** Thymeleaf 파서 주석 — 설명 글에 나오는 id 이름은 검사에서 뺀다 */
    private static final Pattern PARSER_COMMENT = Pattern.compile("<!--/\\*.*?\\*/-->", Pattern.DOTALL);
    /** 쪽 넘기기 요소 id (화면별 옛 이름 order-page-info 등 포함) */
    private static final Pattern PAGINATION_ID = Pattern.compile("\\bid=\"(page-prev|page-next|[a-z-]*page-info)\"");
    /** 화면 스크립트 — 공통(/js/common/) 이 아닌 것 */
    private static final Pattern SCREEN_SCRIPT = Pattern.compile("th:src=\"@\\{/js/(?!common/)([^}\"]+\\.js)}\"");
    /** JS 에서 쪽 넘기기를 직접 다루는 흔적 */
    private static final Pattern JS_PAGINATION_COPY = Pattern.compile(
            "function\\s+renderPagination\\b|['\"`](page-prev|page-next|[a-z-]*page-info)['\"`]");

    @Test
    @DisplayName("화면 템플릿은 쪽 넘기기 줄을 직접 쓰지 않고 공통 조각(fragments/list :: pagination)만 쓴다")
    void templatesUsePaginationFragment() throws IOException {
        List<String> problems = new ArrayList<>();
        for (Path file : files(TEMPLATES, ".html")) {
            if (TEMPLATES.relativize(file).startsWith("fragments")) {
                continue; // 공통 조각 자신
            }
            Matcher id = PAGINATION_ID.matcher(read(file));
            while (id.find()) {
                problems.add(TEMPLATES.relativize(file) + ": " + id.group());
            }
        }
        assertThat(problems).as("쪽 넘기기 줄은 <div th:replace=\"%s\"></div> 로 넣으세요", PAGINATION_FRAGMENT).isEmpty();
    }

    @Test
    @DisplayName("쪽 넘기기 조각을 쓰는 화면은 스크립트가 listPage.attach 로 연결하고, 표가 쪽 안내(page-info)를 가리킨다")
    void listScreensAttachCommonBehavior() throws IOException {
        List<String> problems = new ArrayList<>();
        int screens = 0;
        for (Path file : files(TEMPLATES, ".html")) {
            String html = read(file);
            if (!html.contains(PAGINATION_FRAGMENT)) {
                continue;
            }
            screens++;
            String name = TEMPLATES.relativize(file).toString();
            if (!html.contains("aria-describedby=\"page-info\"")) {
                problems.add(name + ": 표에 aria-describedby=\"page-info\" 없음");
            }
            List<String> attached = new ArrayList<>();
            Matcher script = SCREEN_SCRIPT.matcher(html);
            while (script.find()) {
                Path js = SCRIPTS.resolve(script.group(1));
                if (Files.exists(js) && read(js).contains("window.listPage.attach(")) {
                    attached.add(script.group(1));
                }
            }
            if (attached.size() != 1) {
                problems.add(name + ": listPage.attach 를 부르는 화면 스크립트가 " + attached.size() + "개 " + attached + " (1개여야 함)");
            }
        }
        assertThat(screens).as("쪽 넘기기 조각을 쓰는 화면을 찾지 못함 — 조각 이름·검사 확인").isGreaterThanOrEqualTo(MIN_LIST_SCREENS);
        assertThat(problems).isEmpty();
    }

    @Test
    @DisplayName("화면 JS 에 renderPagination 사본이나 쪽 넘기기 버튼 직접 연결이 없다 (공통 list-page.js 만)")
    void scriptsDoNotCopyPagination() throws IOException {
        List<String> problems = new ArrayList<>();
        for (Path file : files(SCRIPTS, ".js")) {
            if (file.equals(COMMON_SCRIPT)) {
                continue;
            }
            Matcher copy = JS_PAGINATION_COPY.matcher(read(file));
            while (copy.find()) {
                problems.add(SCRIPTS.relativize(file) + ": " + copy.group());
            }
        }
        assertThat(read(COMMON_SCRIPT)).as("공통 부품이 쪽 넘기기를 그린다").contains("function renderPagination");
        assertThat(problems).as("쪽 넘기기는 window.listPage.attach({...}) 와 list.fetch(...) 로 연결하세요").isEmpty();
    }

    @Test
    @DisplayName("공통 스크립트 조각이 list-page.js 를 화면 도우미(ui.js) 다음에 싣는다")
    void layoutLoadsListPageScript() throws IOException {
        String layout = read(TEMPLATES.resolve("fragments/layout.html"));
        int scriptsStart = layout.indexOf("th:fragment=\"scripts\"");
        assertThat(scriptsStart).as("layout :: scripts 조각").isPositive();
        String scripts = layout.substring(scriptsStart);
        int ui = scripts.indexOf("/js/common/ui.js");
        int listPage = scripts.indexOf("/js/common/list-page.js");
        assertThat(ui).isPositive();
        assertThat(listPage).as("scripts 조각에 list-page.js").isGreaterThan(ui);
        assertThat(COMMON_SCRIPT).exists();
    }

    private static List<Path> files(Path root, String suffix) throws IOException {
        try (Stream<Path> walk = Files.walk(root)) {
            return walk.filter(p -> p.toString().endsWith(suffix)).sorted().toList();
        }
    }

    /** 파일 내용 (템플릿은 파서 주석을 뺀다 — 설명 글의 예시가 검사에 걸리지 않게) */
    private static String read(Path file) throws IOException {
        String text = Files.readString(file, StandardCharsets.UTF_8);
        return file.toString().endsWith(".html") ? PARSER_COMMENT.matcher(text).replaceAll("") : text;
    }
}
