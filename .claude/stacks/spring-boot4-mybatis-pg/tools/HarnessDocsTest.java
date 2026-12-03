package your.project.config; // 복사 후 자기 프로젝트 테스트 패키지로 바꾼다

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.io.Reader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Properties;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 하네스 문서 검사 — AI 개발 하네스(`.claude/`, `CLAUDE.md`)가 실제 코드·파일과 어긋나면 빌드를 실패시킨다.
 *
 * <p><b>왜</b>: AI 는 지침에 적힌 경로·이름을 그대로 따라간다. 코드를 바꾸고 지침을 안 고치면 다음 작업에서
 * 없는 파일을 본보기로 찾거나 낡은 패턴을 만든다. "지침도 같은 커밋에서 고친다"(하네스 원칙 10)를 빌드로 강제한다.</p>
 *
 * <table>
 *   <caption>검사 항목 (실패 메시지는 "파일:줄 — 무엇이 — 어떻게 고치나")</caption>
 *   <tr><td>1</td><td>지침·README 의 마크다운 상대 링크가 실제 파일을 가리킨다</td></tr>
 *   <tr><td>2</td><td>`CLAUDE.md` 의 `@` 자동 로드 경로가 존재한다 (깨지면 지침이 조용히 빠지는 가장 위험한 경우)</td></tr>
 *   <tr><td>3</td><td>프로젝트 지침에 적은 파일 경로·클래스·`클래스#메서드` 가 존재한다</td></tr>
 *   <tr><td>4</td><td>함정 번호(`S-0XX`, `P-0XX`)가 실제 항목과 맞다 — 참조 대상 존재, 중복 없음, 목차 누락 없음</td></tr>
 *   <tr><td>5</td><td>범용·스택 층에 프로젝트 정보(이름·패키지·Task ID 등)가 없다 — 다른 프로젝트로 가져갈 때 정보 누출 방지</td></tr>
 *   <tr><td>6</td><td>자동 로드 파일이 너무 길지 않다 (매 대화 맥락 차지)</td></tr>
 *   <tr><td>7</td><td>스택 팩의 복사용 원본(`.claude/stacks/{스택}/tools/HarnessDocsTest.java`)과 이 파일이 같다</td></tr>
 * </table>
 *
 * <p><b>재사용</b>: 이 파일에는 프로젝트 값이 없다. 프로젝트마다 다른 값은 {@value #CONFIG_FILE} 에 둔다.
 * 다른 프로젝트에서는 스택 팩의 원본을 테스트 폴더에 복사하고(패키지 선언만 바꿈) 설정 파일을 만든다.
 * 의존성: JUnit 5, AssertJ (Spring 불필요). 설명: `.claude/harness/README.md`</p>
 *
 * <p><b>한계</b>: 이름이 <i>존재하는지</i>만 본다. 지침의 설명이 내용상 맞는지는 검토로 보완한다.</p>
 */
@DisplayName("하네스 문서 검사 (지침 ↔ 코드 일치)")
class HarnessDocsTest {

    /** 프로젝트별 설정 파일 (저장소 루트 기준) */
    static final String CONFIG_FILE = ".claude/project/harness-check.properties";

    // ===== 패턴 =====
    private static final Pattern MD_LINK = Pattern.compile("\\[[^\\]]*]\\(([^)\\s]+)\\)");
    private static final Pattern IMPORT = Pattern.compile("^@(\\S+)\\s*$");
    private static final Pattern CODE_SPAN = Pattern.compile("`([^`\\n]+)`");
    private static final Pattern FENCE = Pattern.compile("^\\s*```");
    private static final Pattern PATH_TOKEN = Pattern.compile(
            "^[A-Za-z0-9_./-]+\\.(java|xml|sql|html|js|css|gradle|yml|yaml|properties|md)$");
    private static final Pattern CLASS_TOKEN = Pattern.compile(
            "^((?:[a-z0-9_]+/)*)([A-Z][A-Za-z0-9]+)(?:([#.])([a-z][A-Za-z0-9_]*))?$");
    private static final Pattern ITEM_HEADING = Pattern.compile("^### ([SP]-\\d{3}) ", Pattern.MULTILINE);
    private static final Pattern ITEM_REF = Pattern.compile("\\b([SP]-\\d{3})\\b");

    /** 이름 끝이 이것이면 "이 프로젝트의 클래스" 로 보고 존재를 검사한다 (그 외 대문자 단어는 일반 용어일 수 있어 검사 안 함) */
    private static final List<String> CLASS_SUFFIXES = List.of(
            "Test", "Tests", "Service", "Controller", "Mapper", "Config", "Filter", "Handler", "Store", "Recorder",
            "Generator", "Writer", "Policy", "Provider", "Starter", "Limiter", "Properties", "Bootstrap", "Factory",
            "Request", "Response", "Param", "Condition", "Exception", "Initializer", "Checker", "Session", "Outcome",
            "Repository", "Resolver", "Validator", "Converter", "Listener", "Scheduler", "Job", "Client", "Util", "Utils");

    // ===== 실제 저장소 검사 =====

    private final Path root = findRepoRoot();
    private final Config config = Config.load(root);

    @Test
    @DisplayName("1. 지침·README 의 마크다운 상대 링크가 실제 파일을 가리킨다")
    void markdownLinksResolve() {
        assertThat(checkLinks(root, config)).as(hint("링크 대상을 고치거나 파일 이동을 되돌린다")).isEmpty();
    }

    @Test
    @DisplayName("2. CLAUDE.md 의 @ 자동 로드 경로가 모두 존재한다 (깨지면 지침이 조용히 빠짐)")
    void autoloadImportsResolve() {
        assertThat(checkImports(root)).as(hint("@ 경로를 실제 지침 파일 위치로 고친다")).isEmpty();
    }

    @Test
    @DisplayName("3. 프로젝트 지침에 적은 파일 경로·클래스·클래스#메서드 가 실제로 존재한다")
    void codeReferencesExist() {
        assertThat(checkCodeRefs(root, config))
                .as(hint("이름이 바뀌었으면 지침을 같은 커밋에서 고친다 (harness/maintenance.md 2장). "
                        + "외부 라이브러리 클래스면 " + CONFIG_FILE + " 의 refs.external 에 추가"))
                .isEmpty();
    }

    @Test
    @DisplayName("4. 함정 번호(S-/P-)는 참조 대상이 있고, 중복이 없고, 목차에 모두 실려 있다")
    void troubleshootingIdsConsistent() {
        assertThat(checkItemIds(root, config)).as(hint("항목을 추가·수정했으면 목차(README)와 참조를 함께 고친다")).isEmpty();
    }

    @Test
    @DisplayName("5. 범용·스택 층에 프로젝트 정보(이름·패키지·Task ID 등)가 없다")
    void genericLayersHaveNoProjectInfo() {
        assertThat(checkLeaks(root, config))
                .as(hint("범용·스택 층에는 역할 이름으로 일반화해 쓴다. 프로젝트 고유 내용은 .claude/project/ 로 (harness/maintenance.md 1장)"))
                .isEmpty();
    }

    @Test
    @DisplayName("6. 자동 로드 지침은 짧게 유지된다 (매 대화 맥락 차지)")
    void autoloadFilesStayShort() {
        assertThat(checkAutoloadSize(root, config))
                .as(hint("세부 내용은 작업별 필수 지침·템플릿·스택 팩으로 내린다"))
                .isEmpty();
    }

    @Test
    @DisplayName("7. 스택 팩의 복사용 원본과 이 테스트 파일이 같다 (패키지 선언 제외)")
    void stackToolCopyInSync() {
        assertThat(checkToolCopy(root)).as(hint("두 파일 중 고친 쪽을 다른 쪽에 그대로 복사한다 (패키지 선언만 다르게)")).isEmpty();
    }

    private static String hint(String fix) {
        return "하네스 문서가 코드와 어긋남 — " + fix;
    }

    // ===== 검사기 자체 테스트 (가짜 저장소로 위반을 잡는지 확인) =====

    @Nested
    @DisplayName("검사기 자체 — 위반을 실제로 잡는다")
    class SelfTest {

        @TempDir
        Path repo;

        @Test
        @DisplayName("깨진 링크와 @ 경로를 잡는다 (http·앵커 링크는 무시)")
        void detectsBrokenLinksAndImports() throws IOException {
            write("CLAUDE.md", "@.claude/project/00.md\n@.claude/missing.md\n[ok](.claude/project/00.md) [web](https://x.y) [a](#top)");
            write(".claude/project/00.md", "[bad](nope.md)");
            Config cfg = Config.defaults();

            assertThat(checkImports(repo)).singleElement().asString().contains("missing.md");
            assertThat(checkLinks(repo, cfg)).singleElement().asString().contains(".claude/project/00.md:1").contains("nope.md");
        }

        @Test
        @DisplayName("없는 파일(../ 상대 경로 포함)·클래스·메서드를 잡고, 외부 클래스 예외 목록과 자리표시자는 건너뛴다")
        void detectsMissingCodeRefs() throws IOException {
            write("src/main/java/a/OrderService.java", "class OrderService { void create() {} }");
            write(".claude/harness/maintenance.md", "규칙");
            write(".claude/project/03.md", String.join("\n",
                    "`OrderService` `OrderService#create` `OrderService#delete` `GhostController`",
                    "`../harness/maintenance.md` `../harness/none.md`",
                    "`src/main/java/a/OrderService.java` `docs/none.md` `V{n}__x.sql` `LogoutFilter`",
                    "```", "`InsideFenceService`", "```"));
            Config cfg = Config.defaults().withExternal(Set.of("LogoutFilter"));

            assertThat(checkCodeRefs(repo, cfg)).hasSize(4)
                    .anySatisfy(v -> assertThat(v).contains("../harness/none.md"))
                    .anySatisfy(v -> assertThat(v).contains("OrderService#delete"))
                    .anySatisfy(v -> assertThat(v).contains("GhostController"))
                    .anySatisfy(v -> assertThat(v).contains("docs/none.md"));
        }

        @Test
        @DisplayName("함정 번호: 없는 번호 참조·중복·목차 누락을 잡는다")
        void detectsIdProblems() throws IOException {
            write(".claude/stacks/x/troubleshooting/README.md", "- S-001 하나");
            write(".claude/stacks/x/troubleshooting/a.md", "### S-001 하나\n### S-002 둘\n### S-002 둘 중복");
            write(".claude/project/troubleshooting/README.md", "### P-001 고유\n| S-001 | 연결 |");
            write(".claude/project/04.md", "참고 S-001, P-001, S-099");
            Config cfg = Config.defaults();

            assertThat(checkItemIds(repo, cfg))
                    .anySatisfy(v -> assertThat(v).contains("S-099"))
                    .anySatisfy(v -> assertThat(v).contains("중복").contains("S-002"))
                    .anySatisfy(v -> assertThat(v).contains("목차").contains("S-002"));
        }

        @Test
        @DisplayName("범용 층의 금지어(프로젝트 정보)를 줄 번호와 함께 잡는다")
        void detectsLeaks() throws IOException {
            write(".claude/harness/principles.md", "범용 원칙\n이 문장에는 Acme 가 들어 있다");
            Config cfg = Config.defaults().withForbidden(Pattern.compile("(?i)acme"));

            assertThat(checkLeaks(repo, cfg)).singleElement().asString().contains("principles.md:2");
        }

        @Test
        @DisplayName("자동 로드 파일이 상한 줄 수를 넘으면 잡는다")
        void detectsLongAutoload() throws IOException {
            write("CLAUDE.md", "@.claude/harness/principles.md");
            write(".claude/harness/principles.md", "줄\n".repeat(11));
            Config cfg = Config.defaults().withAutoloadMaxLines(10);

            assertThat(checkAutoloadSize(repo, cfg)).singleElement().asString().contains("11");
        }

        @Test
        @DisplayName("복사용 원본이 다르면 잡는다 (패키지 선언 차이는 무시)")
        void detectsToolCopyDrift() throws IOException {
            write("src/test/java/a/HarnessDocsTest.java", "package a;\nclass HarnessDocsTest {}\n");
            write(".claude/stacks/x/tools/HarnessDocsTest.java", "package your.pkg; // 복사 후 바꾼다\nclass HarnessDocsTest {}\n");
            assertThat(checkToolCopy(repo)).isEmpty();

            write(".claude/stacks/x/tools/HarnessDocsTest.java", "package your.pkg;\nclass HarnessDocsTest { int changed; }\n");
            assertThat(checkToolCopy(repo)).singleElement().asString().contains("tools/HarnessDocsTest.java");
        }

        private void write(String relative, String content) throws IOException {
            Path file = repo.resolve(relative);
            Files.createDirectories(file.getParent());
            Files.writeString(file, content, StandardCharsets.UTF_8);
        }
    }

    // ===== 검사 구현 (정적 — 실제 저장소와 가짜 저장소에 같은 로직) =====

    /** 1. 마크다운 상대 링크 */
    static List<String> checkLinks(Path root, Config cfg) {
        List<String> violations = new ArrayList<>();
        for (Path md : markdownFiles(root, cfg)) {
            forEachLine(md, false, (no, line) -> {
                Matcher m = MD_LINK.matcher(line);
                while (m.find()) {
                    String target = m.group(1);
                    if (target.startsWith("http://") || target.startsWith("https://") || target.startsWith("#")
                            || target.startsWith("mailto:")) {
                        continue;
                    }
                    String path = target.split("#", 2)[0];
                    if (!path.isEmpty() && !Files.exists(md.getParent().resolve(path).normalize())) {
                        violations.add(rel(root, md) + ":" + no + " — 링크 대상 없음: " + target);
                    }
                }
            });
        }
        return violations;
    }

    /** 2. CLAUDE.md 의 @ 가져오기 */
    static List<String> checkImports(Path root) {
        List<String> violations = new ArrayList<>();
        Path claude = root.resolve("CLAUDE.md");
        if (!Files.exists(claude)) {
            return violations;
        }
        forEachLine(claude, true, (no, line) -> {
            Matcher m = IMPORT.matcher(line);
            if (m.matches() && !Files.isRegularFile(root.resolve(m.group(1)).normalize())) {
                violations.add("CLAUDE.md:" + no + " — 자동 로드 파일 없음: @" + m.group(1));
            }
        });
        return violations;
    }

    /** 3. 프로젝트 지침의 코드 참조 */
    static List<String> checkCodeRefs(Path root, Config cfg) {
        FileIndex index = FileIndex.of(root);
        List<String> violations = new ArrayList<>();
        for (Path md : filesUnder(root, cfg.refDirs(), ".md")) {
            forEachLine(md, true, (no, line) -> {
                Matcher m = CODE_SPAN.matcher(line);
                while (m.find()) {
                    String token = m.group(1).trim();
                    if (token.contains("{") || token.contains("*") || token.contains(" ")) {
                        continue; // 자리표시자·패턴·문장
                    }
                    String problem = checkToken(token, md, index, cfg);
                    if (problem != null) {
                        violations.add(rel(root, md) + ":" + no + " — " + problem);
                    }
                }
            });
        }
        return violations;
    }

    /**
     * 코드 참조 1개 검사. 문제가 없으면 null.
     * 파일 경로: `../` 로 시작하면 문서 위치 기준 상대 경로로, 그 외는 저장소 안에서 이름 끝이 일치하는 파일로 찾는다.
     * 클래스: 프로젝트 클래스로 보이는 이름(접미사 목록, 또는 `클래스#메서드`)만 검사하고, 외부 클래스 예외 목록은 건너뛴다.
     */
    private static String checkToken(String token, Path md, FileIndex index, Config cfg) {
        if (PATH_TOKEN.matcher(token).matches()) {
            boolean exists = token.startsWith("../")
                    ? Files.exists(md.getParent().resolve(token).normalize())
                    : index.findBySuffix(token).isPresent();
            return exists ? null : "파일 없음: " + token;
        }
        Matcher c = CLASS_TOKEN.matcher(token);
        if (!c.matches()) {
            return null;
        }
        String dir = c.group(1);
        String className = c.group(2);
        String sep = c.group(3);
        String member = c.group(4);
        boolean looksLikeOurs = CLASS_SUFFIXES.stream().anyMatch(className::endsWith) || "#".equals(sep);
        if (!looksLikeOurs || cfg.external().contains(className)) {
            return null;
        }
        Optional<Path> source = index.findBySuffix(dir + className + ".java");
        if (source.isEmpty()) {
            return "클래스 없음: " + token;
        }
        if (member != null && !Pattern.compile("\\b" + Pattern.quote(member) + "\\s*\\(").matcher(read(source.get())).find()) {
            return "메서드 없음: " + token;
        }
        return null;
    }

    /** 4. 함정 번호 */
    static List<String> checkItemIds(Path root, Config cfg) {
        List<String> violations = new ArrayList<>();
        Map<String, String> defined = new HashMap<>();
        Map<Path, Set<String>> headingsByDir = new HashMap<>();
        for (Path md : filesUnder(root, List.of(".claude"), ".md")) {
            if (!md.toString().contains("troubleshooting")) {
                continue;
            }
            Matcher m = ITEM_HEADING.matcher(read(md));
            while (m.find()) {
                String id = m.group(1);
                String previous = defined.putIfAbsent(id, rel(root, md));
                if (previous != null) {
                    violations.add("함정 번호 중복: " + id + " (" + previous + ", " + rel(root, md) + ")");
                }
                headingsByDir.computeIfAbsent(md.getParent(), k -> new LinkedHashSet<>()).add(id);
            }
        }
        // 목차: 각 troubleshooting 폴더의 README.md 에 그 폴더 항목 번호가 모두 실려 있어야 한다
        headingsByDir.forEach((dir, ids) -> {
            Path readme = dir.resolve("README.md");
            if (Files.exists(readme)) {
                String index = read(readme);
                ids.stream().filter(id -> !index.contains(id))
                        .forEach(id -> violations.add(rel(root, readme) + " — 목차에 없음: " + id));
            }
        });
        // 참조: 하네스 문서 어디서든 쓰인 번호는 정의돼 있어야 한다
        for (Path md : markdownFiles(root, cfg)) {
            forEachLine(md, false, (no, line) -> {
                Matcher m = ITEM_REF.matcher(line);
                while (m.find()) {
                    if (!defined.containsKey(m.group(1))) {
                        violations.add(rel(root, md) + ":" + no + " — 없는 함정 번호: " + m.group(1));
                    }
                }
            });
        }
        return violations;
    }

    /** 5. 범용·스택 층 금지어 */
    static List<String> checkLeaks(Path root, Config cfg) {
        List<String> violations = new ArrayList<>();
        if (cfg.forbidden() == null) {
            return violations;
        }
        for (Path file : filesUnder(root, cfg.genericDirs(), null)) {
            forEachLine(file, false, (no, line) -> {
                Matcher m = cfg.forbidden().matcher(line);
                if (m.find()) {
                    violations.add(rel(root, file) + ":" + no + " — 프로젝트 정보 '" + m.group() + "'");
                }
            });
        }
        return violations;
    }

    /** 6. 자동 로드 파일 길이 */
    static List<String> checkAutoloadSize(Path root, Config cfg) {
        List<String> violations = new ArrayList<>();
        Path claude = root.resolve("CLAUDE.md");
        if (!Files.exists(claude)) {
            return violations;
        }
        forEachLine(claude, true, (no, line) -> {
            Matcher m = IMPORT.matcher(line);
            if (m.matches()) {
                Path target = root.resolve(m.group(1)).normalize();
                if (Files.isRegularFile(target)) {
                    long lines = read(target).lines().count();
                    if (lines > cfg.autoloadMaxLines()) {
                        violations.add(m.group(1) + " — " + lines + "줄 (상한 " + cfg.autoloadMaxLines() + "줄)");
                    }
                }
            }
        });
        return violations;
    }

    /** 7. 스택 팩 복사용 원본 동기화 */
    static List<String> checkToolCopy(Path root) {
        List<String> violations = new ArrayList<>();
        String self = HarnessDocsTest.class.getSimpleName() + ".java";
        Optional<Path> source = FileIndex.of(root).all().stream()
                .filter(p -> p.getFileName().toString().equals(self) && !rel(root, p).startsWith(".claude/"))
                .findFirst();
        if (source.isEmpty()) {
            return violations;
        }
        String body = withoutPackage(read(source.get()));
        for (Path copy : filesUnder(root, List.of(".claude/stacks"), ".java")) {
            if (copy.getFileName().toString().equals(self) && !withoutPackage(read(copy)).equals(body)) {
                violations.add(rel(root, copy) + " — " + rel(root, source.get()) + " 와 내용이 다름");
            }
        }
        return violations;
    }

    // ===== 도구 =====

    /** 하네스 문서: `.claude/` 아래 모든 .md + 설정의 추가 문서 */
    private static List<Path> markdownFiles(Path root, Config cfg) {
        List<Path> files = new ArrayList<>(filesUnder(root, List.of(".claude"), ".md"));
        for (String extra : cfg.extraDocs()) {
            Path p = root.resolve(extra);
            if (Files.isRegularFile(p)) {
                files.add(p);
            }
        }
        return files;
    }

    private static List<Path> filesUnder(Path root, List<String> dirs, String extension) {
        List<Path> result = new ArrayList<>();
        for (String dir : dirs) {
            Path base = root.resolve(dir);
            if (Files.isRegularFile(base)) {
                result.add(base);
                continue;
            }
            if (!Files.isDirectory(base)) {
                continue;
            }
            try (Stream<Path> walk = Files.walk(base)) {
                walk.filter(Files::isRegularFile)
                        .filter(p -> extension == null || p.toString().endsWith(extension))
                        .sorted()
                        .forEach(result::add);
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }
        return result;
    }

    /** 줄 단위 처리. skipFences 면 ``` 코드 블록 안은 건너뛴다 (예시 코드의 이름은 검사하지 않음) */
    private static void forEachLine(Path file, boolean skipFences, LineConsumer consumer) {
        String[] lines = read(file).split("\n", -1);
        boolean inFence = false;
        for (int i = 0; i < lines.length; i++) {
            if (skipFences && FENCE.matcher(lines[i]).find()) {
                inFence = !inFence;
                continue;
            }
            if (!inFence) {
                consumer.accept(i + 1, lines[i]);
            }
        }
    }

    @FunctionalInterface
    private interface LineConsumer {
        void accept(int lineNo, String line);
    }

    private static String read(Path file) {
        try {
            return Files.readString(file, StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static String withoutPackage(String source) {
        // 패키지 줄 전체(뒤에 붙은 안내 주석 포함)를 빼고 비교한다
        return source.replaceFirst("(?m)^package [^;]+;[^\\n]*", "").strip();
    }

    private static String rel(Path root, Path file) {
        return root.relativize(file).toString().replace('\\', '/');
    }

    /** 테스트 작업 폴더에서 위로 올라가며 CLAUDE.md 가 있는 저장소 루트를 찾는다 */
    private static Path findRepoRoot() {
        Path dir = Path.of("").toAbsolutePath();
        while (dir != null && !Files.exists(dir.resolve("CLAUDE.md"))) {
            dir = dir.getParent();
        }
        if (dir == null) {
            throw new IllegalStateException("CLAUDE.md 가 있는 저장소 루트를 찾지 못했습니다.");
        }
        return dir;
    }

    /** 저장소 파일 목록 (빌드 산출물·VCS·의존성 폴더 제외) — 이름 끝으로 찾기 */
    private record FileIndex(List<Path> all, Path root) {

        private static final Set<String> SKIP = Set.of("build", ".git", ".gradle", "node_modules", "out", "target", ".idea");

        static FileIndex of(Path root) {
            List<Path> files = new ArrayList<>();
            try (Stream<Path> walk = Files.walk(root)) {
                walk.filter(Files::isRegularFile)
                        .filter(p -> root.relativize(p).getNameCount() > 0
                                && Arrays.stream(root.relativize(p).toString().split("[/\\\\]")).noneMatch(SKIP::contains))
                        .forEach(files::add);
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
            return new FileIndex(files, root);
        }

        Optional<Path> findBySuffix(String suffix) {
            String normalized = suffix.startsWith("./") ? suffix.substring(2) : suffix;
            return all.stream()
                    .filter(p -> {
                        String r = rel(root, p);
                        return r.equals(normalized) || r.endsWith("/" + normalized);
                    })
                    .findFirst();
        }
    }

    /**
     * 프로젝트별 설정 ({@value #CONFIG_FILE}). 없으면 기본값으로 동작한다 (금지어 검사는 생략).
     *
     * @param genericDirs      범용·스택 층 — 프로젝트 정보 금지 (`generic.dirs`)
     * @param forbidden        금지어 정규식 (`generic.forbidden`)
     * @param refDirs          코드 참조를 검사할 문서 (`refs.dirs`)
     * @param external         검사하지 않을 외부 라이브러리 클래스명 (`refs.external`)
     * @param extraDocs        `.claude/` 밖에서 링크·번호를 검사할 문서 (`docs.extra`)
     * @param autoloadMaxLines 자동 로드 파일 1개의 최대 줄 수 (`autoload.max-lines`)
     */
    record Config(List<String> genericDirs, Pattern forbidden, List<String> refDirs, Set<String> external,
                  List<String> extraDocs, int autoloadMaxLines) {

        static Config defaults() {
            return new Config(List.of(".claude/harness", ".claude/stacks", ".claude/skills"), null,
                    List.of(".claude/project", "CLAUDE.md"), Set.of(), List.of("CLAUDE.md", "README.md"), 150);
        }

        static Config load(Path root) {
            Path file = root.resolve(CONFIG_FILE);
            Config base = defaults();
            if (!Files.exists(file)) {
                return base;
            }
            Properties p = new Properties();
            try (Reader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
                p.load(reader);
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
            String forbidden = p.getProperty("generic.forbidden", "").strip();
            return new Config(
                    list(p, "generic.dirs", base.genericDirs()),
                    forbidden.isEmpty() ? null : Pattern.compile(forbidden),
                    list(p, "refs.dirs", base.refDirs()),
                    new HashSet<>(list(p, "refs.external", List.of())),
                    list(p, "docs.extra", base.extraDocs()),
                    Integer.parseInt(p.getProperty("autoload.max-lines", String.valueOf(base.autoloadMaxLines())).strip()));
        }

        private static List<String> list(Properties p, String key, List<String> fallback) {
            String value = p.getProperty(key);
            if (value == null || value.isBlank()) {
                return fallback;
            }
            return Arrays.stream(value.split(",")).map(String::strip).filter(s -> !s.isEmpty()).toList();
        }

        Config withExternal(Set<String> names) {
            return new Config(genericDirs, forbidden, refDirs, names, extraDocs, autoloadMaxLines);
        }

        Config withForbidden(Pattern pattern) {
            return new Config(genericDirs, pattern, refDirs, external, extraDocs, autoloadMaxLines);
        }

        Config withAutoloadMaxLines(int max) {
            return new Config(genericDirs, forbidden, refDirs, external, extraDocs, max);
        }
    }
}
