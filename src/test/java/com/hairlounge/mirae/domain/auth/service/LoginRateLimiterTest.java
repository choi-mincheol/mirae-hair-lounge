package com.hairlounge.mirae.domain.auth.service;

import com.hairlounge.mirae.global.config.AuthConfig;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.redis.test.autoconfigure.DataRedisTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.redis.core.StringRedisTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * {@link LoginRateLimiter} 통합 테스트 — 설치된 로컬 Redis 15번 DB. (T01-03, ISMS W-11)
 *
 * <p>IP 는 테스트마다 고유한 가짜 값을 써서 다른 테스트·개발 서버의 카운터와 섞이지 않게 하고, 끝나면 만든 키만 지운다.</p>
 */
@DataRedisTest(properties = "spring.data.redis.database=15")
@Import({AuthConfig.class, LoginRateLimiter.class})
class LoginRateLimiterTest {

    private final List<String> createdKeys = new ArrayList<>();

    @Autowired
    private LoginRateLimiter rateLimiter;

    @Autowired
    private StringRedisTemplate redis;

    @AfterEach
    void cleanUp() {
        redis.delete(createdKeys);
    }

    @Test
    @DisplayName("같은 IP 는 1분에 20번까지 허용하고 21번째부터 거부한다")
    void allowsUpToLimitPerMinute() {
        String ip = newIp();
        for (int i = 1; i <= 20; i++) {
            assertThat(rateLimiter.tryAcquire(ip)).as("%d번째 요청", i).isTrue();
        }
        assertThat(rateLimiter.tryAcquire(ip)).as("21번째 요청").isFalse();
        assertThat(rateLimiter.tryAcquire(ip)).as("22번째 요청").isFalse();
    }

    @Test
    @DisplayName("카운터에는 항상 1분 이하의 만료 시간이 걸려 있다 (영구 차단되는 일 없음)")
    void counterAlwaysHasTtl() {
        String ip = newIp();
        rateLimiter.tryAcquire(ip);
        rateLimiter.tryAcquire(ip);

        Long ttl = redis.getExpire(LoginRateLimiter.KEY_PREFIX + ip, TimeUnit.SECONDS);
        assertThat(ttl).isBetween(1L, 60L);
        assertThat(redis.opsForValue().get(LoginRateLimiter.KEY_PREFIX + ip)).isEqualTo("2");
    }

    @Test
    @DisplayName("IP 가 다르면 따로 센다 (한 IP 가 막혀도 다른 IP 는 영향 없음)")
    void countsPerIp() {
        String blocked = newIp();
        for (int i = 0; i < 21; i++) {
            rateLimiter.tryAcquire(blocked);
        }

        assertThat(rateLimiter.tryAcquire(blocked)).isFalse();
        assertThat(rateLimiter.tryAcquire(newIp())).isTrue();
    }

    private String newIp() {
        String ip = "test-" + UUID.randomUUID();
        createdKeys.add(LoginRateLimiter.KEY_PREFIX + ip);
        return ip;
    }
}
