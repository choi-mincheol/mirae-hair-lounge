package com.hairlounge.mirae.config;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.env.YamlPropertySourceLoader;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.env.PropertySource;

import java.io.IOException;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 임시 개발 로그인·Spring 기본 계정 제거 확인. (T00-06 에서 추가한 임시 개발 로그인을 T01-04 에서 제거)
 *
 * <p>T01-04 부터 로그인은 DB 계정(app_user)으로만 한다. 하드코딩·자동 생성 계정이 다시 생기지 않도록
 * 설정 파일을 검사한다. (ISMS A-11 — 기본/초기 계정 관리)</p>
 */
class DevLoginPropertiesTest {

    private static final String KEY = "spring.security.user.password";

    @Test
    @DisplayName("어떤 프로파일에도 Spring 기본 계정 비밀번호(임시 개발 로그인) 설정이 없다")
    void noDevLoginPasswordAnywhere() throws IOException {
        for (String file : List.of("application.yml", "application-local.yml", "application-prod.yml")) {
            assertThat(load(file).getProperty(KEY)).as("%s 에 %s 가 없어야 한다", file, KEY).isNull();
            assertThat(load(file).getProperty("spring.security.user.name")).as(file).isNull();
        }
    }

    @Test
    @DisplayName("Spring Boot 기본 계정 자동 생성(UserDetailsServiceAutoConfiguration)을 끈다")
    void defaultUserAutoConfigurationIsExcluded() throws IOException {
        assertThat(String.valueOf(load("application.yml").getProperty("spring.autoconfigure.exclude")))
                .contains("org.springframework.boot.security.autoconfigure.UserDetailsServiceAutoConfiguration");
    }

    private static PropertySource<?> load(String fileName) throws IOException {
        List<PropertySource<?>> sources = new YamlPropertySourceLoader().load(fileName, new ClassPathResource(fileName));
        assertThat(sources).as("%s 가 클래스패스에 있어야 한다", fileName).isNotEmpty();
        return sources.getFirst();
    }
}
