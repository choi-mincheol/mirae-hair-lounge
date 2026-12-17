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
 * 화면 날짜 도우미 가드 — T10-03 (계획: docs/11-common-parts-plan.md 3장).
 * 날짜 칸 값·오늘·기본 기간·일시 표시가 화면 JS 마다 다시 복사되지 않게 한다
 * (2026-12-11 사용자 지시 "공통으로 사용할 수 있을 만한 걸 뽑아서 공통으로 — 한 번 작업으로 수정되게").
 *
 * <table>
 *   <tr><th>검사</th><th>막는 것</th></tr>
 *   <tr><td>화면 JS(공통 폴더 밖)에 {@code toDateValue}·{@code today}·{@code browserToday}·{@code formatDateTime}·{@code formatDate} 함수 정의 금지</td>
 *       <td>같은 날짜 함수가 화면마다 생겨 표시 모양이 어긋남 (T10-03 전: 일시 표시 6곳이 빈 값·잘못된 값 처리가 제각각)</td></tr>
 *   <tr><td>화면 JS 에 {@code padStart(2, '0')} 금지</td>
 *       <td>함수 이름만 바꿔 날짜·시간 글자를 직접 조립하는 사본 (공통 {@code window.ui} 의 날짜 함수를 쓴다)</td></tr>
 *   <tr><td>공통 {@code ui.js} 가 날짜 함수를 내보낸다</td>
 *       <td>화면이 {@code window.ui} 에서 꺼내는 함수가 없어 화면 전체가 멈춤</td></tr>
 * </table>
 * 이 테스트를 끄거나 약하게 바꾸지 않는다. 사용법: {@code .claude/project/03-common-parts.md} 6절 화면 도우미.
 */
class DateHelperGuardTest {

    private static final Path SCRIPTS = Path.of("src/main/resources/static/js");
    private static final Path COMMON = SCRIPTS.resolve("common");
    /** 공통으로 옮긴 날짜 함수 이름 — 화면에서 같은 이름으로 다시 정의하면 사본 */
    private static final Pattern DATE_FUNCTION = Pattern.compile(
            "\\bfunction\\s+(toDateValue|today|browserToday|formatDateTime|formatDate)\\s*\\(");
    /** 날짜·시간 두 자리 맞춤 — 화면에서 날짜 글자를 직접 조립하는 흔적 */
    private static final Pattern PAD_TWO = Pattern.compile("padStart\\(\\s*2\\s*,\\s*['\"]0['\"]\\s*\\)");
    /** ui.js 가 내보내야 하는 날짜 함수 */
    private static final List<String> EXPORTED = List.of("toDateValue", "today", "recentDays", "thisMonth", "formatDateTime", "formatDate");

    @Test
    @DisplayName("화면 JS 에 날짜 함수(toDateValue·today·formatDateTime 등) 사본이나 padStart 날짜 조립이 없다 — window.ui 만 쓴다")
    void screensUseCommonDateHelpers() throws IOException {
        List<String> problems = new ArrayList<>();
        int checked = 0;
        for (Path file : screenScripts()) {
            checked++;
            String js = Files.readString(file, StandardCharsets.UTF_8);
            for (Pattern pattern : List.of(DATE_FUNCTION, PAD_TWO)) {
                Matcher m = pattern.matcher(js);
                while (m.find()) {
                    problems.add(SCRIPTS.relativize(file) + ": " + m.group());
                }
            }
        }
        assertThat(checked).as("화면 JS 를 찾지 못함 — 경로 확인").isGreaterThan(10);
        assertThat(problems).as("날짜는 window.ui 의 toDateValue·today·recentDays·thisMonth·formatDateTime·formatDate 를 쓰세요").isEmpty();
    }

    @Test
    @DisplayName("공통 ui.js 가 날짜 함수 6개를 window.ui 로 내보낸다")
    void uiExportsDateHelpers() throws IOException {
        String ui = Files.readString(COMMON.resolve("ui.js"), StandardCharsets.UTF_8);
        int exportStart = ui.indexOf("window.ui = Object.freeze(");
        assertThat(exportStart).as("window.ui 내보내기").isPositive();
        String exported = ui.substring(exportStart);
        for (String name : EXPORTED) {
            assertThat(ui).as("ui.js 에 function %s", name).containsPattern("\\bfunction\\s+" + name + "\\s*\\(");
            assertThat(exported).as("window.ui 에 %s", name).containsPattern("\\b" + name + "\\b");
        }
    }

    /** 공통 폴더(js/common) 밖의 화면 스크립트 */
    private static List<Path> screenScripts() throws IOException {
        try (Stream<Path> walk = Files.walk(SCRIPTS)) {
            return walk.filter(p -> p.toString().endsWith(".js") && !p.startsWith(COMMON)).sorted().toList();
        }
    }
}
