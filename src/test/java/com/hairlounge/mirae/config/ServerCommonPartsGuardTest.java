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
 * 서버 공통 부품 가드 — T10-04 (계획: docs/11-common-parts-plan.md 3장).
 * 조회 기간 검사와 선택 입력 칸 정리가 서비스마다 다시 복사되지 않게 한다
 * (2026-12-11 사용자 지시 "공통으로 사용할 수 있을 만한 걸 뽑아서 공통으로 — 한 번 작업으로 수정되게").
 *
 * <table>
 *   <tr><th>검사</th><th>막는 것</th></tr>
 *   <tr><td>운영 코드에 기간 오류 문구("시작일은 종료일보다"·"조회 기간은 최대"·"시작일과 종료일을 함께")는
 *       {@code global/common/SearchPeriod} 에만</td>
 *       <td>기간 검사 사본 (T10-04 전: 서비스 6곳 — 문구·필드·최대 기간을 바꿀 때 한 곳을 빠뜨림)</td></tr>
 *   <tr><td>운영 코드에 {@code blankToNull} 메서드 정의·{@code isBlank() ? null} 은 {@code global/util/Texts} 에만</td>
 *       <td>빈 글자 정리 사본 (T10-04 전: 9곳 — {@code trim}/{@code strip} 이 섞여 전각 공백 처리가 제각각)</td></tr>
 * </table>
 * 이 테스트를 끄거나 약하게 바꾸지 않는다. 사용법: {@code .claude/project/03-common-parts.md} 1절·3절.
 */
class ServerCommonPartsGuardTest {

    private static final Path MAIN = Path.of("src/main/java/com/hairlounge/mirae");
    private static final Path SEARCH_PERIOD = MAIN.resolve("global/common/SearchPeriod.java");
    private static final Path TEXTS = MAIN.resolve("global/util/Texts.java");

    /** 기간 검사 오류 문구 — SearchPeriod 밖에 나오면 사본 */
    private static final Pattern PERIOD_MESSAGE = Pattern.compile("시작일은 종료일보다|조회 기간은 최대|시작일과 종료일을 함께");
    /** 빈 글자 → null 정리 — 메서드를 다시 만들거나 같은 식을 그 자리에서 쓰면 사본 */
    private static final Pattern BLANK_TO_NULL = Pattern.compile(
            "\\bString\\s+blankToNull\\s*\\(|isBlank\\(\\)\\s*\\?\\s*null");

    @Test
    @DisplayName("조회 기간 오류 문구는 SearchPeriod 에만 있다 — 서비스는 SearchPeriod.check·resolve 를 쓴다")
    void periodChecksUseSearchPeriod() throws IOException {
        assertThat(Files.readString(SEARCH_PERIOD, StandardCharsets.UTF_8)).as("공통 부품에 문구가 있어야 함")
                .contains("시작일은 종료일보다", "조회 기간은 최대", "시작일과 종료일을 함께");
        assertThat(findOutside(SEARCH_PERIOD, PERIOD_MESSAGE))
                .as("기간 검사는 global/common/SearchPeriod 의 check·resolve 를 쓰세요").isEmpty();
    }

    @Test
    @DisplayName("빈 글자 → null 정리는 Texts.blankToNull 에만 있다 — 서비스에 사본(메서드·isBlank() ? null)이 없다")
    void blankToNullUsesTexts() throws IOException {
        assertThat(Files.readString(TEXTS, StandardCharsets.UTF_8)).as("공통 부품에 blankToNull 이 있어야 함")
                .containsPattern(BLANK_TO_NULL);
        assertThat(findOutside(TEXTS, BLANK_TO_NULL))
                .as("선택 입력 칸 정리는 global/util/Texts.blankToNull 을 쓰세요 (static import)").isEmpty();
    }

    /** 공통 부품 파일 하나를 빼고 운영 코드 전체에서 패턴이 나오는 곳 ("파일:줄: 내용") */
    private static List<String> findOutside(Path owner, Pattern pattern) throws IOException {
        List<String> found = new ArrayList<>();
        int checked = 0;
        try (Stream<Path> walk = Files.walk(MAIN)) {
            for (Path file : walk.filter(p -> p.toString().endsWith(".java") && !p.equals(owner)).sorted().toList()) {
                checked++;
                List<String> lines = Files.readAllLines(file, StandardCharsets.UTF_8);
                for (int i = 0; i < lines.size(); i++) {
                    Matcher m = pattern.matcher(lines.get(i));
                    if (m.find()) {
                        found.add(MAIN.relativize(file) + ":" + (i + 1) + ": " + lines.get(i).strip());
                    }
                }
            }
        }
        assertThat(checked).as("운영 코드를 찾지 못함 — 경로 확인").isGreaterThan(100);
        return found;
    }
}
