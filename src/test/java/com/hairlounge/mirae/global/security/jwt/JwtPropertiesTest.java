package com.hairlounge.mirae.global.security.jwt;

import com.hairlounge.mirae.global.config.ClockConfig;
import com.hairlounge.mirae.global.config.JwtConfig;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.env.YamlPropertySourceLoader;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.core.io.ClassPathResource;

import java.io.IOException;
import java.security.SecureRandom;
import java.time.Duration;
import java.util.Base64;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * JWT 시크릿 필수화 테스트 — 없거나 약하면 앱이 기동되지 않는다. (T01-02, ISMS C-3)
 *
 * <p>{@link ApplicationContextRunner} 로 {@link JwtConfig} 만 띄워, 실제 기동과 같은 설정 바인딩 단계에서 실패하는지 확인한다.
 * 시크릿은 실행할 때 무작위로 만든다.</p>
 */
class JwtPropertiesTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withUserConfiguration(ClockConfig.class, JwtConfig.class)
            .withPropertyValues("mirae.jwt.access-token-ttl=15m", "mirae.jwt.issuer=mirae-erp");

    @Test
    @DisplayName("올바른 시크릿(256bit 이상 Base64)이면 기동되고 JwtProvider 가 등록된다")
    void startsWithValidSecret() {
        runner.withPropertyValues("mirae.jwt.secret=" + randomSecret(32))
                .run(context -> assertThat(context).hasNotFailed().hasSingleBean(JwtProvider.class));
    }

    @Test
    @DisplayName("시크릿이 없으면 기동되지 않고, 원인과 생성 방법을 알려 준다")
    void failsWithoutSecret() {
        runner.run(context -> assertThat(context).hasFailed()
                .getFailure().rootCause().hasMessageContaining("설정되지 않았습니다").hasMessageContaining("openssl rand -base64 48"));
    }

    @Test
    @DisplayName("시크릿이 Base64 형식이 아니면 기동되지 않는다 (예: 문서 예시 문구를 그대로 둔 경우)")
    void failsWithNonBase64Secret() {
        runner.withPropertyValues("mirae.jwt.secret=여기에_openssl_rand_-base64_48_결과")
                .run(context -> assertThat(context).hasFailed()
                        .getFailure().rootCause().hasMessageContaining("Base64"));
    }

    @Test
    @DisplayName("시크릿이 256bit 미만이면 기동되지 않는다 (31바이트 거부, 오류 메시지에 시크릿 값 없음)")
    void failsWithShortSecret() {
        String shortSecret = randomSecret(31);
        runner.withPropertyValues("mirae.jwt.secret=" + shortSecret)
                .run(context -> assertThat(context).hasFailed()
                        .getFailure().rootCause()
                        .hasMessageContaining("256bit")
                        .hasMessageContaining("248bit")
                        .satisfies(e -> assertThat(e.getMessage()).doesNotContain(shortSecret)));
    }

    @Test
    @DisplayName("설정 객체를 문자열로 출력해도 시크릿은 보이지 않는다")
    void toStringHidesSecret() {
        String secret = randomSecret(32);
        JwtProperties properties = new JwtProperties(secret, Duration.ofMinutes(15), "mirae-erp");

        assertThat(properties.toString()).doesNotContain(secret).contains("[PROTECTED]");
    }

    @Test
    @DisplayName("application.yml 의 시크릿은 기본값 없는 환경변수 참조이고, 유효시간은 15분이다")
    void yamlReferencesSecretWithoutDefault() throws IOException {
        var yaml = new YamlPropertySourceLoader().load("application", new ClassPathResource("application.yml")).getFirst();

        assertThat(yaml.getProperty("mirae.jwt.secret")).isEqualTo("${MIRAE_JWT_SECRET}");
        assertThat(yaml.getProperty("mirae.jwt.access-token-ttl")).isEqualTo("15m");
        assertThat(yaml.getProperty("mirae.jwt.issuer")).isEqualTo("mirae-erp");
    }

    private static String randomSecret(int bytes) {
        byte[] key = new byte[bytes];
        new SecureRandom().nextBytes(key);
        return Base64.getEncoder().encodeToString(key);
    }
}
