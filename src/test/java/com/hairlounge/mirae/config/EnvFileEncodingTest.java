package com.hairlounge.mirae.config;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.env.YamlPropertySourceLoader;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.io.ClassPathResource;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 비밀 값 파일(~/.mirae/mirae.env) 한글 인코딩 회귀 테스트. (T01-07 보완, 2026-12-01)
 *
 * <p><b>배경</b>: Spring Boot 는 {@code .properties} 파일을 기본적으로 ISO-8859-1 로 읽는다. mirae.env 는 UTF-8 이므로,
 * 인코딩을 지정하지 않으면 한글 값(예: {@code MIRAE_INIT_ADMIN_NAME=최대표})이 깨진 채 읽혀 DB 에 저장된다. (실제 발생)
 * → application-local.yml 의 가져오기 설정에 {@code [encoding=utf-8]} 을 붙였다.</p>
 *
 * <p>application-local.yml 의 <b>실제 가져오기 설정 문자열</b>을 그대로 읽어, 임시 폴더의 mirae.env 로 경로만 바꿔
 * Spring Boot 의 설정 가져오기를 실제로 실행한다. (개발 PC 의 진짜 mirae.env 는 건드리지 않음)</p>
 */
class EnvFileEncodingTest {

    private static final String KOREAN = "최대표";

    @TempDir
    Path home;

    @Test
    @DisplayName("application-local.yml 의 설정대로 읽으면 mirae.env 의 한글 값이 깨지지 않는다")
    void configuredImportReadsUtf8() throws IOException {
        String configured = localImportSetting();

        assertThat(readNameWithImport(configured)).isEqualTo(KOREAN);
    }

    @Test
    @DisplayName("인코딩 지정([encoding=utf-8])이 빠지면 한글이 깨진다 — 이 설정이 필요한 이유")
    void withoutEncodingHintKoreanIsBroken() throws IOException {
        String withoutHint = localImportSetting().replace("[encoding=utf-8]", "");

        assertThat(readNameWithImport(withoutHint)).isNotEqualTo(KOREAN);
    }

    /** application-local.yml 의 spring.config.import 값 (예: optional:file:${user.home}/.mirae/mirae.env[.properties][encoding=utf-8]) */
    private static String localImportSetting() throws IOException {
        Object value = new YamlPropertySourceLoader()
                .load("application-local", new ClassPathResource("application-local.yml"))
                .getFirst().getProperty("spring.config.import");
        assertThat(value).as("application-local.yml 에 spring.config.import 가 있어야 한다").isNotNull();
        return value.toString();
    }

    /**
     * 임시 폴더에 UTF-8 mirae.env 를 만들고, 주어진 가져오기 설정(경로만 임시 폴더로 바꿈)으로 앱을 띄워 값을 읽는다.
     * application.yml 등 실제 설정 파일은 읽지 않도록 설정 파일 이름을 존재하지 않는 값으로 둔다.
     */
    private String readNameWithImport(String importSetting) throws IOException {
        Path mirae = Files.createDirectories(home.resolve(".mirae"));
        Files.writeString(mirae.resolve("mirae.env"), "MIRAE_TEST_NAME=" + KOREAN + "\n", StandardCharsets.UTF_8);

        SpringApplication app = new SpringApplication(EmptyConfig.class);
        app.setWebApplicationType(WebApplicationType.NONE);
        app.setLogStartupInfo(false);
        try (ConfigurableApplicationContext context = app.run(
                "--spring.config.name=env-encoding-test-no-such-file",
                "--spring.main.banner-mode=off",
                "--spring.config.import=" + importSetting.replace("${user.home}", home.toString()))) {
            return context.getEnvironment().getProperty("MIRAE_TEST_NAME");
        }
    }

    /** 빈이 하나도 없는 최소 설정 — 설정 가져오기만 확인한다 */
    @Configuration(proxyBeanMethods = false)
    static class EmptyConfig {
    }
}
