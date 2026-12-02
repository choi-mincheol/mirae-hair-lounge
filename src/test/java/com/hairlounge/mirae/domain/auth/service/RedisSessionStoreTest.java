package com.hairlounge.mirae.domain.auth.service;

import com.hairlounge.mirae.domain.user.domain.UserRole;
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

        long userId = newUserId();
        sessionStore.create(new LoginSession(sid, userId, UserRole.USER, "테스트", SecureTokens.sha256(refreshToken), loginAt, "127.0.0.1", "Chrome/1"));

        Map<Object, Object> fields = redis.opsForHash().entries(key(sid));
        assertThat(fields)
                .containsEntry("userId", String.valueOf(userId))
                .containsEntry("role", "USER")
                .containsEntry("name", "테스트")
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

        sessionStore.create(new LoginSession(sid, newUserId(), UserRole.USER, "테스트", "h", Instant.now(), "127.0.0.1", "ua"));

        Long ttl = redis.getExpire(key(sid), TimeUnit.SECONDS);
        assertThat(ttl).isBetween(1790L, 1800L);
    }

    @Test
    @DisplayName("브라우저 정보는 300자까지만 저장하고, 없으면 빈 값으로 저장한다")
    void userAgentIsTruncated() {
        String longSid = SecureTokens.newToken();
        String nullSid = SecureTokens.newToken();

        sessionStore.create(new LoginSession(longSid, newUserId(), UserRole.USER, "테스트", "h", Instant.now(), "127.0.0.1", "x".repeat(500)));
        sessionStore.create(new LoginSession(nullSid, newUserId(), UserRole.USER, "테스트", "h", Instant.now(), "127.0.0.1", null));

        assertThat((String) redis.opsForHash().get(key(longSid), "ua")).hasSize(300);
        assertThat(redis.opsForHash().get(key(nullSid), "ua")).isEqualTo("");
    }

    @Test
    @DisplayName("세션 존재 확인: 만든 세션은 true, 없는(삭제·만료된) 세션은 false (T01-04)")
    void existsReflectsSession() {
        String sid = SecureTokens.newToken();
        sessionStore.create(new LoginSession(sid, newUserId(), UserRole.USER, "테스트", "h", Instant.now(), "127.0.0.1", "ua"));
        key(sid);

        assertThat(sessionStore.exists(sid)).isTrue();
        assertThat(sessionStore.exists("no-such-" + SecureTokens.newToken())).isFalse();

        redis.delete(RedisSessionStore.SESSION_KEY_PREFIX + sid);
        assertThat(sessionStore.exists(sid)).isFalse();
    }

    // ===== T01-05: 조회·연장·회전·동시 세션·삭제·블랙리스트 (Lua 원자 처리) =====

    @Test
    @DisplayName("세션 조회: 사용자 ID·역할·이름·로그인 시각을 돌려준다 (DB 없이 재발급용)")
    void findReturnsSessionSummary() {
        long userId = newUserId();
        String sid = createSession(userId, Instant.parse("2026-12-01T01:00:00Z"));

        StoredSession found = sessionStore.find(sid).orElseThrow();

        assertThat(found.userId()).isEqualTo(userId);
        assertThat(found.role()).isEqualTo(UserRole.USER);
        assertThat(found.userName()).isEqualTo("테스트");
        assertThat(found.loginAt()).isEqualTo(Instant.parse("2026-12-01T01:00:00Z"));
        assertThat(sessionStore.find("no-such-" + SecureTokens.newToken())).isEmpty();
    }

    @Test
    @DisplayName("touch: 남은 TTL 이 줄어든 세션을 다시 30분으로 늘린다, 없는 세션은 false")
    void touchExtendsTtl() {
        String sid = createSession(newUserId(), Instant.now());
        redis.expire(RedisSessionStore.SESSION_KEY_PREFIX + sid, java.time.Duration.ofSeconds(60));

        assertThat(sessionStore.touch(sid)).isTrue();
        assertThat(redis.getExpire(RedisSessionStore.SESSION_KEY_PREFIX + sid, TimeUnit.SECONDS)).isBetween(1790L, 1800L);
        assertThat(sessionStore.touch("no-such-" + SecureTokens.newToken())).isFalse();
    }

    @Test
    @DisplayName("회전: 현재 토큰 → ROTATED, 방금 바뀐 이전 토큰(유예 안) → GRACE, 유예 지나서 → REUSED, 엉뚱한 토큰 → INVALID, 없는 세션 → NOT_FOUND")
    void rotateOutcomes() {
        String sid = createSession(newUserId(), Instant.now());
        Instant t0 = Instant.parse("2026-12-01T10:00:00Z");
        java.time.Duration grace = java.time.Duration.ofSeconds(10);

        assertThat(sessionStore.rotate(sid, "h", "h2", t0, grace)).isEqualTo(RotationResult.ROTATED);
        assertThat(sessionStore.rotate(sid, "h", "h3", t0.plusSeconds(5), grace)).as("유예 안의 이전 토큰").isEqualTo(RotationResult.GRACE);
        assertThat(sessionStore.rotate(sid, "h", "h3", t0.plusSeconds(11), grace)).as("유예 지난 이전 토큰").isEqualTo(RotationResult.REUSED);
        assertThat(sessionStore.rotate(sid, "zzz", "h3", t0, grace)).isEqualTo(RotationResult.INVALID);
        assertThat(sessionStore.rotate(sid, "h2", "h3", t0.plusSeconds(20), grace)).as("새 토큰으로 다시 회전").isEqualTo(RotationResult.ROTATED);
        assertThat(sessionStore.rotate("no-such-" + SecureTokens.newToken(), "h", "x", t0, grace)).isEqualTo(RotationResult.NOT_FOUND);
    }

    @Test
    @DisplayName("동시 세션 한도 2: 3번째 로그인 시 가장 오래된 세션이 종료되고 그 ID 를 돌려준다 (ISMS A-9)")
    void thirdLoginEvictsOldest() {
        long userId = newUserId();
        String first = createSession(userId, Instant.parse("2026-12-01T01:00:00Z"));
        String second = createSession(userId, Instant.parse("2026-12-01T02:00:00Z"));
        String third = SecureTokens.newToken();
        key(third);

        java.util.List<String> evicted = sessionStore.create(new LoginSession(third, userId, UserRole.USER, "테스트", "h",
                Instant.parse("2026-12-01T03:00:00Z"), "127.0.0.1", "ua"));

        assertThat(evicted).containsExactly(first);
        assertThat(sessionStore.exists(first)).isFalse();
        assertThat(sessionStore.exists(second)).isTrue();
        assertThat(sessionStore.exists(third)).isTrue();
        assertThat(redis.opsForZSet().range(RedisSessionStore.USER_SESSIONS_KEY_PREFIX + userId, 0, -1))
                .containsExactly(second, third);
    }

    @Test
    @DisplayName("사용자 세션 일괄 종료: 남길 세션만 남기고 종료, null 이면 전부 종료")
    void deleteAllForUser() {
        long userId = newUserId();
        String keep = createSession(userId, Instant.parse("2026-12-01T01:00:00Z"));
        String other = createSession(userId, Instant.parse("2026-12-01T02:00:00Z"));

        assertThat(sessionStore.deleteAllForUser(userId, keep)).isEqualTo(1);
        assertThat(sessionStore.exists(keep)).isTrue();
        assertThat(sessionStore.exists(other)).isFalse();

        assertThat(sessionStore.deleteAllForUser(userId, null)).isEqualTo(1);
        assertThat(sessionStore.exists(keep)).isFalse();
    }

    @Test
    @DisplayName("세션 삭제는 사용자 목록에서도 빠진다")
    void deleteRemovesFromUserList() {
        long userId = newUserId();
        String sid = createSession(userId, Instant.now());

        sessionStore.delete(sid, userId);

        assertThat(sessionStore.exists(sid)).isFalse();
        assertThat(redis.opsForZSet().range(RedisSessionStore.USER_SESSIONS_KEY_PREFIX + userId, 0, -1)).doesNotContain(sid);
    }

    @Test
    @DisplayName("블랙리스트: 남은 시간만큼 TTL 로 저장, 0 이하이면 저장하지 않음")
    void blacklistWithTtl() {
        String jti = "jti-" + SecureTokens.newToken();
        String expiredJti = "jti-" + SecureTokens.newToken();
        createdKeys.add(RedisSessionStore.BLACKLIST_KEY_PREFIX + jti);
        createdKeys.add(RedisSessionStore.BLACKLIST_KEY_PREFIX + expiredJti);

        sessionStore.blacklist(jti, java.time.Duration.ofMinutes(5));
        sessionStore.blacklist(expiredJti, java.time.Duration.ZERO);

        assertThat(sessionStore.isBlacklisted(jti)).isTrue();
        assertThat(redis.getExpire(RedisSessionStore.BLACKLIST_KEY_PREFIX + jti, TimeUnit.SECONDS)).isBetween(290L, 300L);
        assertThat(sessionStore.isBlacklisted(expiredJti)).isFalse();
    }

    @Test
    @DisplayName("비밀번호 변경 필요 표시: 세션에 저장되어 조회되고, 변경 완료 표시 후 false (T01-06)")
    void passwordChangeFlag() {
        long userId = newUserId();
        String sid = SecureTokens.newToken();
        key(sid);
        sessionStore.create(new LoginSession(sid, userId, UserRole.USER, "테스트", "h", Instant.now(), "127.0.0.1", "ua", true));

        assertThat(sessionStore.find(sid).orElseThrow().mustChangePassword()).isTrue();
        sessionStore.markPasswordChanged(sid);
        assertThat(sessionStore.find(sid).orElseThrow().mustChangePassword()).isFalse();

        // 없는 세션에 표시해도 키를 새로 만들지 않는다
        String missing = "no-such-" + SecureTokens.newToken();
        sessionStore.markPasswordChanged(missing);
        assertThat(redis.hasKey(RedisSessionStore.SESSION_KEY_PREFIX + missing)).isFalse();
    }

    /** 고유한 가짜 사용자 ID (다른 테스트·개발 데이터와 겹치지 않게) */
    private long newUserId() {
        long userId = 9_000_000_000L + (long) (Math.random() * 1_000_000_000L);
        createdKeys.add(RedisSessionStore.USER_SESSIONS_KEY_PREFIX + userId);
        return userId;
    }

    private String createSession(long userId, Instant loginAt) {
        String sid = SecureTokens.newToken();
        key(sid);
        sessionStore.create(new LoginSession(sid, userId, UserRole.USER, "테스트", "h", loginAt, "127.0.0.1", "ua"));
        return sid;
    }

    private String key(String sid) {
        String key = RedisSessionStore.SESSION_KEY_PREFIX + sid;
        createdKeys.add(key);
        return key;
    }
}
