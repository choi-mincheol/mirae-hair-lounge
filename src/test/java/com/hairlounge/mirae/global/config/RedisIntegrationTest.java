package com.hairlounge.mirae.global.config;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.redis.test.autoconfigure.DataRedisTest;
import org.springframework.data.redis.connection.RedisConnection;
import org.springframework.data.redis.connection.RedisStandaloneConfiguration;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.data.redis.core.StringRedisTemplate;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.fail;

/**
 * 실제 로컬 Redis 연결 통합 테스트. (T00-05, 테스트 방식 ① 로컬 Redis — 2026-12-01 승인)
 *
 * <p><b>전제:</b> 이 PC 에 Redis 가 실행 중이어야 한다. (macOS: brew services start redis / Windows: docs/10-dev-environment.md)
 * 비밀번호는 application-local.yml 이 읽는 ~/.mirae/mirae.env 의 MIRAE_REDIS_PASSWORD 를 쓴다.
 * Redis 가 꺼져 있으면 건너뛰지 않고 해결 방법과 함께 <b>실패</b>한다. (테스트 비활성화 금지 원칙)</p>
 *
 * <p><b>개발 데이터 보호:</b> 앱은 0번 DB 를 쓰고 이 테스트는 <b>15번 DB</b> 를 쓴다.
 * 테스트 키에는 고유 접두사를 붙이고 테스트가 끝나면 만든 키만 지운다. (FLUSHDB 같은 전체 삭제는 쓰지 않음)</p>
 *
 * <p>검증하는 자료형·명령은 실제 설계에서 쓰는 것들이다. (docs/09-redis-guide.md 3장)</p>
 * <ul>
 *   <li>String + TTL: 로그아웃 블랙리스트 ({@code auth:blacklist:{jti}})</li>
 *   <li>INCR + TTL: 로그인 요청 횟수 제한 ({@code auth:login-rate:{ip}})</li>
 *   <li>Hash + TTL 연장: 로그인 세션 ({@code auth:session:{sid}})</li>
 *   <li>Sorted Set: 사용자별 세션 목록, 동시 세션 2개 제한 ({@code auth:user-sessions:{userId}})</li>
 * </ul>
 */
@DataRedisTest(properties = "spring.data.redis.database=" + RedisIntegrationTest.TEST_DATABASE)
class RedisIntegrationTest {

    /** 테스트 전용 DB 번호 (앱은 0번) */
    static final int TEST_DATABASE = 15;

    /** 이번 테스트 실행에서 만든 키를 구분하는 접두사 (동시에 여러 번 실행해도 서로 간섭하지 않게 난수 포함) */
    private final String prefix = "test:t00-05:" + UUID.randomUUID() + ":";
    private final List<String> createdKeys = new ArrayList<>();

    @Autowired
    private StringRedisTemplate redis;

    @Autowired
    private LettuceConnectionFactory connectionFactory;

    /** Redis 가 꺼져 있을 때 "왜 실패했는지"를 바로 알 수 있게 먼저 확인한다. */
    @BeforeEach
    void requireRunningRedis() {
        try (RedisConnection connection = connectionFactory.getConnection()) {
            connection.ping();
        } catch (RuntimeException e) {
            fail("로컬 Redis 에 연결할 수 없습니다. Redis 를 실행하고(macOS: 'brew services start redis', "
                    + "Windows: docs/10-dev-environment.md 의 Redis 항목), "
                    + "~/.mirae/mirae.env 의 MIRAE_REDIS_PASSWORD 를 확인하세요. (원인: " + e.getClass().getSimpleName() + ")", e);
        }
    }

    @AfterEach
    void deleteCreatedKeys() {
        if (!createdKeys.isEmpty()) {
            redis.delete(createdKeys);
        }
    }

    @Test
    @DisplayName("PING 에 PONG 으로 응답하고, 테스트는 15번 DB 에 접속한다 (앱의 0번 DB 와 분리)")
    void pingAndUsesTestDatabase() {
        String reply = redis.execute(RedisConnection::ping, true);

        assertThat(reply).isEqualTo("PONG");
        assertThat(connectionFactory.getDatabase()).isEqualTo(TEST_DATABASE);
    }

    @Test
    @DisplayName("비밀번호 없이 접속하면 Redis 가 거부한다 (requirepass 동작 확인, ISMS O-2)")
    void rejectsConnectionWithoutPassword() {
        RedisStandaloneConfiguration noPassword = new RedisStandaloneConfiguration(
                connectionFactory.getHostName(), connectionFactory.getPort());
        LettuceConnectionFactory unauthenticated = new LettuceConnectionFactory(noPassword);
        unauthenticated.afterPropertiesSet();
        unauthenticated.start();
        try {
            assertThatThrownBy(() -> {
                try (RedisConnection connection = unauthenticated.getConnection()) {
                    connection.ping();
                }
            }).hasStackTraceContaining("NOAUTH");
        } finally {
            unauthenticated.destroy();
        }
    }

    @Test
    @DisplayName("문자열 저장·조회와 TTL: 지정한 시간이 남아 있고, 시간이 지나면 자동 삭제된다 (블랙리스트 용도)")
    void stringWithTtlExpiresAutomatically() throws InterruptedException {
        String longLived = key("blacklist-long");
        String shortLived = key("blacklist-short");

        redis.opsForValue().set(longLived, "1", Duration.ofSeconds(60));
        redis.opsForValue().set(shortLived, "1", Duration.ofMillis(300));

        assertThat(redis.opsForValue().get(longLived)).isEqualTo("1");
        assertThat(redis.getExpire(longLived, TimeUnit.SECONDS)).isBetween(1L, 60L);

        // 만료 시간(0.3초)이 지나면 Redis 가 스스로 지운다 → 정리 배치가 필요 없는 이유
        Thread.sleep(700);
        assertThat(redis.opsForValue().get(shortLived)).isNull();
        assertThat(redis.hasKey(shortLived)).isFalse();
    }

    @Test
    @DisplayName("INCR 카운터는 1씩 증가하고 TTL 을 걸 수 있다 (로그인 요청 횟수 제한 용도)")
    void counterIncrementsWithTtl() {
        String counter = key("login-rate");

        assertThat(redis.opsForValue().increment(counter)).isEqualTo(1L);
        redis.expire(counter, Duration.ofSeconds(60));
        assertThat(redis.opsForValue().increment(counter)).isEqualTo(2L);
        assertThat(redis.opsForValue().increment(counter)).isEqualTo(3L);

        assertThat(redis.getExpire(counter, TimeUnit.SECONDS)).isBetween(1L, 60L);
    }

    @Test
    @DisplayName("Hash 로 여러 필드를 묶어 저장·조회하고, TTL 을 다시 연장할 수 있다 (로그인 세션 용도)")
    void hashStoresFieldsAndTtlCanBeExtended() {
        String session = key("session");

        redis.opsForHash().putAll(session, Map.of("userId", "1", "ip", "127.0.0.1", "rtHash", "abc123"));
        redis.expire(session, Duration.ofSeconds(10));
        // 요청이 올 때마다 30분으로 연장하는 "슬라이딩 유휴 타임아웃" 과 같은 동작
        Boolean extended = redis.expire(session, Duration.ofSeconds(1800));

        assertThat(extended).isTrue();
        assertThat(redis.opsForHash().entries(session))
                .containsEntry("userId", "1")
                .containsEntry("ip", "127.0.0.1")
                .containsEntry("rtHash", "abc123");
        assertThat(redis.getExpire(session, TimeUnit.SECONDS)).isGreaterThan(10L);
        // 이미 사라진 키의 TTL 연장은 false → "세션 없음(로그아웃 상태)" 판단에 사용
        assertThat(redis.expire(key("no-such-session"), Duration.ofSeconds(1800))).isFalse();
    }

    @Test
    @DisplayName("Sorted Set 은 점수(생성 시각) 순으로 정렬되고, 가장 오래된 항목을 지울 수 있다 (동시 세션 제한 용도)")
    void sortedSetKeepsOrderAndRemovesOldest() {
        String userSessions = key("user-sessions");

        redis.opsForZSet().add(userSessions, "sid-pc", 1000);
        redis.opsForZSet().add(userSessions, "sid-notebook", 2000);
        redis.opsForZSet().add(userSessions, "sid-phone", 3000);

        assertThat(redis.opsForZSet().range(userSessions, 0, -1))
                .containsExactly("sid-pc", "sid-notebook", "sid-phone");

        // 2개를 넘으면 가장 오래된(점수가 가장 작은) 세션부터 정리
        redis.opsForZSet().removeRange(userSessions, 0, 0);
        assertThat(redis.opsForZSet().range(userSessions, 0, -1))
                .containsExactly("sid-notebook", "sid-phone");
    }

    /** 테스트 키를 만들고 정리 대상으로 기록한다. */
    private String key(String name) {
        String key = prefix + name;
        createdKeys.add(key);
        return key;
    }
}
