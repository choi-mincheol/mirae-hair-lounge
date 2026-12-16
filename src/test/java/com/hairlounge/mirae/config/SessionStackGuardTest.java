package com.hairlounge.mirae.config;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.env.YamlPropertySourceLoader;
import org.springframework.core.env.EnumerablePropertySource;
import org.springframework.core.env.PropertySource;
import org.springframework.core.io.ClassPathResource;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 로그인 구성 가드 — 서버 세션 + PostgreSQL 세션 저장소만 쓰고, 걷어낸 JWT·Redis 가 되살아나지 않게 한다. (T11-02)
 *
 * <p>배경: 사용자 2~3명·PC 1대 운영이라 2026-12-16 사용자 승인으로 JWT(T11-01)·Redis(T11-02)를 삭제했다.
 * 다시 넣으려면 새 의존성·보안 설정 승인이 필요하므로(CLAUDE.md 6장), 승인 없이 섞여 들어오면 빌드에서 막는다.
 * 다시 도입하기로 승인되면 이 테스트를 그 결정에 맞게 고친다.</p>
 *
 * <p>컨텍스트를 띄우지 않고 파일만 읽는다 (빌드 스크립트·설정 YAML·운영 소스).</p>
 */
class SessionStackGuardTest {

    private static final Path BUILD_FILE = Path.of("build.gradle");
    private static final Path MAIN_SOURCES = Path.of("src/main/java");
    private static final List<String> PROFILES = List.of("application.yml", "application-local.yml", "application-prod.yml");

    @Test
    @DisplayName("의존성: Spring Session JDBC 는 있고, Redis·JWT 라이브러리는 없다")
    void dependencies() throws IOException {
        String build = Files.readString(BUILD_FILE, StandardCharsets.UTF_8);

        assertThat(build).contains("'org.springframework.boot:spring-boot-starter-session-jdbc'");
        assertThat(build).doesNotContain("data-redis", "session-data-redis", "lettuce", "jedis",
                "oauth2-jose", "oauth2-resource-server", "jjwt", "nimbus-jose");
    }

    @Test
    @DisplayName("설정: 세션은 JDBC(스키마는 Flyway 만), Redis·JWT 설정 키와 비밀 값 참조가 없다")
    void properties() throws IOException {
        PropertySource<?> common = load("application.yml");
        assertThat(common.getProperty("spring.session.jdbc.initialize-schema"))
                .as("세션 테이블은 V9 마이그레이션만 만든다 (앱 계정에 DDL 권한 없음)").isEqualTo("never");

        for (String profile : PROFILES) {
            EnumerablePropertySource<?> source = (EnumerablePropertySource<?>) load(profile);
            for (String key : source.getPropertyNames()) {
                assertThat(key).as("%s 의 설정 키", profile)
                        .doesNotStartWith("spring.data.redis").doesNotStartWith("mirae.jwt")
                        .doesNotStartWith("server.servlet.session.cookie"); // 쿠키는 AuthConfig 코드로 (S-045)
                assertThat(String.valueOf(source.getProperty(key))).as("%s 의 %s 값", profile, key)
                        .doesNotContain("MIRAE_REDIS_PASSWORD", "MIRAE_JWT_SECRET");
            }
        }
    }

    @Test
    @DisplayName("local: 저장소 밖 ~/.mirae/mirae.env 는 선택(optional) — 없어도 기동한다 (필수 비밀 값 없음)")
    void localSecretFileIsOptional() throws IOException {
        assertThat(load("application-local.yml").getProperty("spring.config.import"))
                .isEqualTo("optional:file:${user.home}/.mirae/mirae.env[.properties][encoding=utf-8]");
    }

    @Test
    @DisplayName("운영 소스: Redis·JWT 클래스를 쓰는 import 가 없다")
    void noRedisOrJwtImports() throws IOException {
        List<String> forbidden = List.of("import org.springframework.data.redis", "import io.lettuce",
                "import org.springframework.security.oauth2", "import io.jsonwebtoken", "import com.nimbusds");
        List<String> violations = new ArrayList<>();
        try (Stream<Path> files = Files.walk(MAIN_SOURCES)) {
            for (Path file : files.filter(p -> p.toString().endsWith(".java")).toList()) {
                String source = Files.readString(file, StandardCharsets.UTF_8);
                forbidden.stream().filter(source::contains).forEach(f -> violations.add(file + " → " + f));
            }
        }
        assertThat(violations).as("걷어낸 JWT·Redis 를 다시 쓰려면 승인 필요 (CLAUDE.md 6장)").isEmpty();
    }

    private static PropertySource<?> load(String fileName) throws IOException {
        List<PropertySource<?>> sources = new YamlPropertySourceLoader().load(fileName, new ClassPathResource(fileName));
        assertThat(sources).as("%s 가 클래스패스에 있어야 한다", fileName).isNotEmpty();
        return sources.getFirst();
    }
}
