package com.hairlounge.mirae.config;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 테이블 문서 누락·불일치 검사. (2026-12-01 사용자 지시: 신규 테이블은 항상 테이블 명세서와 DDL 을 docs/tables 에 남긴다)
 *
 * <p>마이그레이션 SQL(src/main/resources/db/migration)에서 {@code CREATE TABLE} 을 모두 찾아,
 * 테이블마다 다음을 확인한다. 하나라도 어기면 빌드가 실패한다.</p>
 * <ol>
 *   <li>{@code docs/tables/{테이블}.md} 문서가 있다</li>
 *   <li>문서의 DDL 이 마이그레이션의 {@code CREATE TABLE} 문과 <b>같다</b> (주석·공백 차이는 무시)
 *       → 테이블을 바꾸고 문서를 안 고치는 실수를 막는다</li>
 *   <li>{@code docs/tables/README.md} 목록에 테이블이 있다</li>
 * </ol>
 *
 * <p>경로는 Gradle 테스트 실행 위치(프로젝트 폴더) 기준이다.</p>
 */
class TableDocsCoverageTest {

    private static final Path MIGRATION_DIR = Path.of("src/main/resources/db/migration");
    private static final Path TABLE_DOCS_DIR = Path.of("docs/tables");

    /** CREATE TABLE 문 전체 (닫는 괄호와 세미콜론이 줄 맨 앞에 오는 이 프로젝트의 작성 규칙 기준) */
    private static final Pattern CREATE_TABLE = Pattern.compile(
            "CREATE TABLE\\s+(\\w+)\\s*\\(.*?\\n\\);", Pattern.DOTALL | Pattern.CASE_INSENSITIVE);

    private static final Pattern SQL_LINE_COMMENT = Pattern.compile("--[^\\n]*");

    @Test
    @DisplayName("마이그레이션으로 만든 모든 테이블은 docs/tables 에 명세서·DDL 문서가 있고, README 목록에 올라 있다")
    void everyTableHasDocument() throws IOException {
        Map<String, String> tables = createTableStatements();
        assertThat(tables).as("마이그레이션에서 CREATE TABLE 을 찾지 못함 (경로 확인)").isNotEmpty();

        String readme = Files.readString(TABLE_DOCS_DIR.resolve("README.md"), StandardCharsets.UTF_8);
        List<String> problems = new ArrayList<>();
        for (String table : tables.keySet()) {
            if (!Files.exists(TABLE_DOCS_DIR.resolve(table + ".md"))) {
                problems.add(table + ": docs/tables/" + table + ".md 문서 없음");
            }
            if (!readme.contains("`" + table + "`")) {
                problems.add(table + ": docs/tables/README.md 목록에 없음");
            }
        }
        assertThat(problems).as("테이블 문서 누락").isEmpty();
    }

    @Test
    @DisplayName("문서의 CREATE TABLE DDL 은 마이그레이션 SQL 과 같다 (주석·공백 제외)")
    void documentDdlMatchesMigration() throws IOException {
        List<String> problems = new ArrayList<>();
        for (Map.Entry<String, String> entry : createTableStatements().entrySet()) {
            Path doc = TABLE_DOCS_DIR.resolve(entry.getKey() + ".md");
            if (!Files.exists(doc)) {
                continue; // 누락은 everyTableHasDocument 에서 보고
            }
            String docDdl = findCreateTable(Files.readString(doc, StandardCharsets.UTF_8), entry.getKey());
            if (docDdl == null) {
                problems.add(entry.getKey() + ": 문서에 CREATE TABLE " + entry.getKey() + " DDL 없음");
            } else if (!normalize(docDdl).equals(normalize(entry.getValue()))) {
                problems.add(entry.getKey() + ": 문서 DDL 이 마이그레이션과 다름 — docs/tables/" + entry.getKey() + ".md 를 갱신하세요");
            }
        }
        assertThat(problems).as("테이블 문서 DDL 불일치").isEmpty();
    }

    /** 모든 마이그레이션 파일의 CREATE TABLE 문 (테이블명 → 문장). 같은 테이블이 다시 나오면 마지막 것을 쓴다 */
    private static Map<String, String> createTableStatements() throws IOException {
        Map<String, String> tables = new LinkedHashMap<>();
        try (Stream<Path> files = Files.list(MIGRATION_DIR)) {
            for (Path file : files.filter(f -> f.toString().endsWith(".sql")).sorted().toList()) {
                Matcher matcher = CREATE_TABLE.matcher(Files.readString(file, StandardCharsets.UTF_8));
                while (matcher.find()) {
                    tables.put(matcher.group(1).toLowerCase(), matcher.group());
                }
            }
        }
        return tables;
    }

    private static String findCreateTable(String text, String table) {
        Matcher matcher = CREATE_TABLE.matcher(text);
        while (matcher.find()) {
            if (matcher.group(1).equalsIgnoreCase(table)) {
                return matcher.group();
            }
        }
        return null;
    }

    /** 비교용 정규화: SQL 한 줄 주석 제거, 연속 공백을 하나로 */
    private static String normalize(String sql) {
        return SQL_LINE_COMMENT.matcher(sql).replaceAll(" ").replaceAll("\\s+", " ").trim();
    }
}
