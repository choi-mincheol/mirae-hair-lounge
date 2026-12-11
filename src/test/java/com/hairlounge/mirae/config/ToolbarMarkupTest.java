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
 * 목록 화면 검색 줄(.toolbar) 모양 가드 — 화면마다 검색 줄이 같은 자리·같은 줄에 오게 한다
 * (2026-12-11 사용자 지시 "재고관리의 검색 영역도 다른 화면과 마찬가지로 줄 맞춰줘").
 *
 * <table>
 *   <tr><th>검사</th><th>막는 것</th></tr>
 *   <tr><td>검색 줄 안의 체크박스 이름표({@code label.form-check})에 {@code toolbar-check}</td>
 *       <td>체크박스가 칸·버튼보다 아래로 처짐 (재고 관리 "안전재고 미달만" — 미수금 화면에만 줄맞춤이 있었음)</td></tr>
 *   <tr><td>카드({@code class="card …"} — 요약·반복 실패 목록 등)는 검색 줄 아래</td>
 *       <td>카드가 검색 줄 위에 있어 그 화면만 검색 줄이 아래로 내려감 (재고 관리 "재고 금액", 접속 기록 "반복 실패 계정")</td></tr>
 * </table>
 * 화면 순서 규칙: 머리말 → 검색 줄 → 요약 → 표 ({@code .claude/project/03-common-parts.md}). 이 테스트를 끄거나 약하게 바꾸지 않는다.
 */
class ToolbarMarkupTest {

    private static final Path TEMPLATES = Path.of("src/main/resources/templates");
    private static final Pattern PARSER_COMMENT = Pattern.compile("<!--/\\*.*?\\*/-->", Pattern.DOTALL);
    private static final Pattern TOOLBAR_FORM = Pattern.compile("<form\\b[^>]*\\bclass=\"[^\"]*\\btoolbar\\b[^\"]*\"[^>]*>(.*?)</form>", Pattern.DOTALL);
    private static final Pattern CHECK_LABEL = Pattern.compile("<label\\b[^>]*\\bclass=\"([^\"]*\\bform-check\\b[^\"]*)\"[^>]*>");
    /** 검색 줄(form) 이 아닌 카드 — section·div 등 class 에 card 가 있는 요소 */
    private static final Pattern OTHER_CARD = Pattern.compile("<(?!form\\b)[a-z]+\\b[^>]*\\bclass=\"(?:card|[^\"]*\\scard)(?:\\s[^\"]*)?\"");

    @Test
    @DisplayName("검색 줄 안의 체크박스는 toolbar-check 로 칸·버튼과 같은 줄에 맞춘다")
    void toolbarChecksAreAligned() throws IOException {
        List<String> problems = new ArrayList<>();
        int toolbars = 0;
        for (Path file : templates()) {
            Matcher form = TOOLBAR_FORM.matcher(read(file));
            while (form.find()) {
                toolbars++;
                Matcher label = CHECK_LABEL.matcher(form.group(1));
                while (label.find()) {
                    if (!label.group(1).matches(".*\\btoolbar-check\\b.*")) {
                        problems.add(TEMPLATES.relativize(file) + ": " + label.group());
                    }
                }
            }
        }
        assertThat(toolbars).as("검색 줄을 찾지 못함 — 검사 정규식 확인").isGreaterThan(5);
        assertThat(problems).as("검색 줄 체크박스에 class=\"form-check toolbar-check\" 를 쓰세요").isEmpty();
    }

    @Test
    @DisplayName("카드(요약·반복 실패 목록 등)는 검색 줄 아래에 둔다 — 화면 순서: 머리말 → 검색 줄 → 요약 → 표")
    void cardsComeAfterToolbar() throws IOException {
        List<String> problems = new ArrayList<>();
        int checked = 0;
        for (Path file : templates()) {
            String html = read(file);
            Matcher form = TOOLBAR_FORM.matcher(html);
            if (!form.find()) {
                continue;
            }
            checked++;
            Matcher card = OTHER_CARD.matcher(html.substring(0, form.start()));
            while (card.find()) {
                problems.add(TEMPLATES.relativize(file) + ": " + card.group());
            }
        }
        assertThat(checked).as("검색 줄이 있는 화면을 찾지 못함 — 검사 정규식 확인").isGreaterThan(5);
        assertThat(problems).as("카드를 검색 줄(<form class=\"toolbar …\">) 아래로 옮기세요 (급한 경고 알림 .alert 은 위에 두어도 된다)").isEmpty();
    }

    private static List<Path> templates() throws IOException {
        try (Stream<Path> files = Files.walk(TEMPLATES)) {
            return files.filter(p -> p.toString().endsWith(".html")).sorted().toList();
        }
    }

    /** 파서 주석(설명)은 화면에 나가지 않으므로 검사에서 뺀다 */
    private static String read(Path file) throws IOException {
        return PARSER_COMMENT.matcher(Files.readString(file, StandardCharsets.UTF_8)).replaceAll("");
    }
}
