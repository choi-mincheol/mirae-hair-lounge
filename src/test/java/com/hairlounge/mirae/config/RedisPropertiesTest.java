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
 * Redis 접속 설정 검증 테스트. (T00-05)
 *
 * <p>검증 목적 — 보안상 중요한 설정이 실수로 바뀌지 않았는지 빌드 단계에서 확인한다.</p>
 * <ul>
 *   <li>같은 PC 안의 Redis(127.0.0.1)에만 접속하고, 응답 제한 시간이 있는지 (ISMS O-1)</li>
 *   <li>비밀번호가 설정 파일에 직접 들어 있지 않고 <b>기본값 없는</b> 참조({@code ${MIRAE_REDIS_PASSWORD}})인지
 *       → 값이 없으면 빈 비밀번호로 접속하는 대신 기동이 실패한다 (ISMS C-1, O-2)</li>
 *   <li>local 프로파일은 저장소 밖 비밀 값 파일(~/.mirae/mirae.env)을 읽는지</li>
 * </ul>
 *
 * <p>컨텍스트를 띄우지 않고 YAML 파일만 직접 읽는다. (실제 접속 동작은 RedisIntegrationTest 에서 검증)</p>
 */
class RedisPropertiesTest {

    private static final String PASSWORD_REFERENCE = "${MIRAE_REDIS_PASSWORD}";

    @Test
    @DisplayName("공통 설정: 127.0.0.1:6379 의 0번 DB 에 접속하고, 접속·응답 제한 시간은 2초이다")
    void commonConnectionSettings() throws IOException {
        PropertySource<?> common = load("application.yml");

        assertThat(property(common, "spring.data.redis.host")).isEqualTo("127.0.0.1");
        assertThat(property(common, "spring.data.redis.port")).isEqualTo("6379");
        assertThat(property(common, "spring.data.redis.database")).isEqualTo("0");
        assertThat(property(common, "spring.data.redis.connect-timeout")).isEqualTo("2s");
        assertThat(property(common, "spring.data.redis.timeout")).isEqualTo("2s");
        // 공통 파일에는 비밀번호 자체를 두지 않는다
        assertThat(common.getProperty("spring.data.redis.password")).isNull();
    }

    @Test
    @DisplayName("prod: Redis 비밀번호는 기본값 없는 환경변수 참조이다")
    void prodPasswordIsEnvironmentReferenceWithoutDefault() throws IOException {
        PropertySource<?> prod = load("application-prod.yml");

        // ${MIRAE_REDIS_PASSWORD:} 처럼 기본값(빈 값)을 두면 비밀번호 없이 접속을 시도하게 되므로 정확히 일치해야 한다
        assertThat(property(prod, "spring.data.redis.password")).isEqualTo(PASSWORD_REFERENCE);
    }

    @Test
    @DisplayName("local: 저장소 밖 ~/.mirae/mirae.env 를 읽고, 비밀번호는 기본값 없는 참조이다")
    void localReadsSecretFileOutsideRepository() throws IOException {
        PropertySource<?> local = load("application-local.yml");

        assertThat(property(local, "spring.config.import"))
                .isEqualTo("optional:file:${user.home}/.mirae/mirae.env[.properties][encoding=utf-8]");
        assertThat(property(local, "spring.data.redis.password")).isEqualTo(PASSWORD_REFERENCE);
    }

    private static PropertySource<?> load(String fileName) throws IOException {
        List<PropertySource<?>> sources = new YamlPropertySourceLoader().load(fileName, new ClassPathResource(fileName));
        assertThat(sources).as("%s 가 클래스패스에 있어야 한다", fileName).isNotEmpty();
        return sources.getFirst();
    }

    /** 설정 값을 문자열로 읽는다. 키가 없으면 어떤 설정이 빠졌는지 알 수 있게 실패시킨다. */
    private static String property(PropertySource<?> source, String key) {
        Object value = source.getProperty(key);
        assertThat(value).as("%s 에 '%s' 가 있어야 한다", source.getName(), key).isNotNull();
        return value.toString();
    }
}
