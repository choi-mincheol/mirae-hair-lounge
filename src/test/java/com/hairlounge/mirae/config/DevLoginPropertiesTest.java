package com.hairlounge.mirae.config;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.env.YamlPropertySourceLoader;
import org.springframework.core.env.PropertySource;
import org.springframework.core.io.ClassPathResource;

import java.io.IOException;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 임시 개발 로그인 비밀번호 설정 검증 테스트. (T00-06 보완, 사용자 요청 2026-12-01)
 *
 * <p>로그인 기능(T01) 전까지 Spring 기본 계정(user)의 비밀번호를 개발자가 정한 값으로 쓰되,
 * <b>그 값이 저장소의 설정 파일에 직접 들어가지 않았는지</b> 확인한다. (CLAUDE.md 2장 11번, ISMS C-1)</p>
 * <ul>
 *   <li>local: 저장소 밖 ~/.mirae/mirae.env 의 {@code MIRAE_DEV_LOGIN_PASSWORD} 참조만 둔다</li>
 *   <li>공통·prod: 개발 로그인 비밀번호 설정 자체가 없어야 한다 (운영에 고정 비밀번호가 새어 들어가지 않게)</li>
 * </ul>
 */
class DevLoginPropertiesTest {

    private static final String KEY = "spring.security.user.password";

    @Test
    @DisplayName("local: 개발 로그인 비밀번호는 저장소 밖 파일의 값을 참조만 한다 (설정 파일에 비밀번호 직접 기재 금지)")
    void localReferencesSecretFileOnly() throws IOException {
        assertThat(load("application-local.yml").getProperty(KEY)).isEqualTo("${MIRAE_DEV_LOGIN_PASSWORD:}");
    }

    @Test
    @DisplayName("공통·prod 설정에는 개발 로그인 비밀번호 설정이 없다")
    void commonAndProdHaveNoDevLoginPassword() throws IOException {
        assertThat(load("application.yml").getProperty(KEY)).isNull();
        assertThat(load("application-prod.yml").getProperty(KEY)).isNull();
    }

    private static PropertySource<?> load(String fileName) throws IOException {
        List<PropertySource<?>> sources = new YamlPropertySourceLoader().load(fileName, new ClassPathResource(fileName));
        assertThat(sources).as("%s 가 클래스패스에 있어야 한다", fileName).isNotEmpty();
        return sources.getFirst();
    }
}
