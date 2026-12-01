package com.hairlounge.mirae.global.config;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.data.redis.autoconfigure.DataRedisAutoConfiguration;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.serializer.StringRedisSerializer;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * {@link RedisConfig} 테스트. (T00-05)
 *
 * <p>Spring Boot 기본 {@code redisTemplate}(Java 직렬화)이 문자열 직렬화 템플릿으로 <b>실제로 교체되는지</b> 확인한다.
 * Redis 서버 접속은 필요 없다. (템플릿 생성 시점에는 연결하지 않음)</p>
 */
class RedisConfigTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(DataRedisAutoConfiguration.class))
            .withUserConfiguration(RedisConfig.class);

    @Test
    @DisplayName("redisTemplate 빈은 키·값·Hash·기본 직렬화가 모두 문자열이다 (Java 직렬화 미사용)")
    void redisTemplateUsesStringSerializersOnly() {
        runner.run(context -> {
            assertThat(context).hasNotFailed();
            RedisTemplate<?, ?> template = context.getBean("redisTemplate", RedisTemplate.class);

            assertThat(template.getKeySerializer()).isInstanceOf(StringRedisSerializer.class);
            assertThat(template.getValueSerializer()).isInstanceOf(StringRedisSerializer.class);
            assertThat(template.getHashKeySerializer()).isInstanceOf(StringRedisSerializer.class);
            assertThat(template.getHashValueSerializer()).isInstanceOf(StringRedisSerializer.class);
            assertThat(template.getDefaultSerializer()).isInstanceOf(StringRedisSerializer.class);
        });
    }

    @Test
    @DisplayName("Spring Boot 기본 redisTemplate 은 만들어지지 않고, StringRedisTemplate 은 그대로 제공된다")
    void bootDefaultRedisTemplateIsReplaced() {
        runner.run(context -> {
            // redisTemplate 이 하나뿐이어야 한다 (기본 템플릿과 우리 템플릿이 동시에 있으면 주입 시 모호)
            assertThat(context.getBeansOfType(RedisTemplate.class))
                    .containsKeys("redisTemplate", "stringRedisTemplate")
                    .hasSize(2);
        });
    }
}
