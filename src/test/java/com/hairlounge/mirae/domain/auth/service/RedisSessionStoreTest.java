package com.hairlounge.mirae.domain.auth.service;

import com.hairlounge.mirae.global.config.AuthConfig;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.redis.test.autoconfigure.DataRedisTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.redis.core.StringRedisTemplate;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * {@link RedisSessionStore} 통합 테스트 — 설치된 로컬 Redis 15번 DB. (T01-03, docs/09-redis-guide.md 3·4장)
 */
@DataRedisTest(properties = "spring.data.redis.database=15")
@Import({AuthConfig.class, RedisSessionStore.class})
class RedisSessionStoreTest {

    private final List<String> createdKeys = new ArrayList<>();

    @Autowired
    private RedisSessionStore sessionStore;

    @Autowired
    private StringRedisTemplate redis;

    @AfterEach
    void cleanUp() {
        redis.delete(createdKeys);
    }

    @Test
    @DisplayName("세션은 auth:session:{sid} Hash 로 저장되고 사용자 ID·RT 해시·로그인 시각·IP·브라우저가 담긴다")
    void storesSessionFields() {
        String sid = SecureTokens.newToken();
        String refreshToken = SecureTokens.newToken();
        Instant loginAt = Instant.parse("2026-12-01T01:00:00Z");

        sessionStore.create(new LoginSession(sid, 7L, SecureTokens.sha256(refreshToken), loginAt, "127.0.0.1", "Chrome/1"));

        Map<Object, Object> fields = redis.opsForHash().entries(key(sid));
        assertThat(fields)
                .containsEntry("userId", "7")
                .containsEntry("rtHash", SecureTokens.sha256(refreshToken))
                .containsEntry("loginAt", "2026-12-01T01:00:00Z")
                .containsEntry("ip", "127.0.0.1")
                .containsEntry("ua", "Chrome/1");
        // Refresh Token 원문은 어디에도 저장되지 않는다
        assertThat(fields.values()).doesNotContain(refreshToken);
    }

    @Test
    @DisplayName("세션에는 유휴 타임아웃(30분) TTL 이 걸려, 활동이 없으면 자동으로 사라진다")
    void sessionHasIdleTimeoutTtl() {
        String sid = SecureTokens.newToken();

        sessionStore.create(new LoginSession(sid, 1L, "h", Instant.now(), "127.0.0.1", "ua"));

        Long ttl = redis.getExpire(key(sid), TimeUnit.SECONDS);
        assertThat(ttl).isBetween(1790L, 1800L);
    }

    @Test
    @DisplayName("브라우저 정보는 300자까지만 저장하고, 없으면 빈 값으로 저장한다")
    void userAgentIsTruncated() {
        String longSid = SecureTokens.newToken();
        String nullSid = SecureTokens.newToken();

        sessionStore.create(new LoginSession(longSid, 1L, "h", Instant.now(), "127.0.0.1", "x".repeat(500)));
        sessionStore.create(new LoginSession(nullSid, 1L, "h", Instant.now(), "127.0.0.1", null));

        assertThat((String) redis.opsForHash().get(key(longSid), "ua")).hasSize(300);
        assertThat(redis.opsForHash().get(key(nullSid), "ua")).isEqualTo("");
    }

    @Test
    @DisplayName("세션 존재 확인: 만든 세션은 true, 없는(삭제·만료된) 세션은 false (T01-04)")
    void existsReflectsSession() {
        String sid = SecureTokens.newToken();
        sessionStore.create(new LoginSession(sid, 1L, "h", Instant.now(), "127.0.0.1", "ua"));
        key(sid);

        assertThat(sessionStore.exists(sid)).isTrue();
        assertThat(sessionStore.exists("no-such-" + SecureTokens.newToken())).isFalse();

        redis.delete(RedisSessionStore.SESSION_KEY_PREFIX + sid);
        assertThat(sessionStore.exists(sid)).isFalse();
    }

    private String key(String sid) {
        String key = RedisSessionStore.SESSION_KEY_PREFIX + sid;
        createdKeys.add(key);
        return key;
    }
}
