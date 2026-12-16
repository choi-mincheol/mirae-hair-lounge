package com.hairlounge.mirae.domain.auth.service;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * {@link LoginRateLimiter} 단위 테스트. (T01-03 규칙 그대로 — T11-01 에서 Redis 대신 앱 메모리로 바뀜)
 *
 * <p>시계를 직접 움직여 1분 구간이 끝나면 다시 허용되는지(영구 차단 없음)까지 확인한다.</p>
 */
class LoginRateLimiterTest {

    private static final Instant START = Instant.parse("2026-12-16T01:00:00Z");

    private final MutableClock clock = new MutableClock(START);
    private final LoginRateLimiter limiter = new LoginRateLimiter(new AuthProperties(5, Duration.ofMinutes(30), 20,
            Duration.ZERO, Duration.ofMinutes(30), false, Duration.ofHours(12), 2), clock);

    @Test
    @DisplayName("같은 IP 는 1분에 20번까지 허용하고 21번째부터 거부한다")
    void allowsUpToLimitPerMinute() {
        for (int i = 1; i <= 20; i++) {
            assertThat(limiter.tryAcquire("10.0.0.1")).as(i + "번째").isTrue();
        }
        assertThat(limiter.tryAcquire("10.0.0.1")).isFalse();
        assertThat(limiter.tryAcquire("10.0.0.1")).isFalse();
    }

    @Test
    @DisplayName("첫 요청부터 1분이 지나면 다시 허용한다 (영구 차단되는 일 없음) — 59.999초까지는 계속 거부")
    void windowEndsAfterOneMinute() {
        for (int i = 0; i < 21; i++) {
            limiter.tryAcquire("10.0.0.2");
        }
        clock.advance(Duration.ofSeconds(59).plusMillis(999));
        assertThat(limiter.tryAcquire("10.0.0.2")).isFalse();

        clock.advance(Duration.ofMillis(1));
        assertThat(limiter.tryAcquire("10.0.0.2")).isTrue();
    }

    @Test
    @DisplayName("IP 가 다르면 따로 센다 (한 IP 가 막혀도 다른 IP 는 영향 없음)")
    void countsPerIp() {
        for (int i = 0; i < 21; i++) {
            limiter.tryAcquire("10.0.0.3");
        }
        assertThat(limiter.tryAcquire("10.0.0.3")).isFalse();
        assertThat(limiter.tryAcquire("10.0.0.4")).isTrue();
    }

    @Test
    @DisplayName("동시에 40번 요청해도 정확히 20번만 허용한다 (같은 IP 의 횟수 증가가 원자적)")
    void concurrentRequestsCountedExactly() throws Exception {
        List<Future<Boolean>> results = new ArrayList<>();
        try (ExecutorService pool = Executors.newFixedThreadPool(8)) {
            for (int i = 0; i < 40; i++) {
                results.add(pool.submit(() -> limiter.tryAcquire("10.0.0.5")));
            }
        }
        long allowed = 0;
        for (Future<Boolean> result : results) {
            if (result.get()) {
                allowed++;
            }
        }
        assertThat(allowed).isEqualTo(20);
    }

    @Test
    @DisplayName("IP 가 많이 쌓이면 끝난 구간을 지워 메모리가 계속 늘지 않는다")
    void expiredWindowsAreCleanedUp() {
        for (int i = 0; i <= LoginRateLimiter.CLEANUP_THRESHOLD; i++) {
            limiter.tryAcquire("old-" + i);
        }
        clock.advance(Duration.ofMinutes(2));
        assertThat(limiter.trackedIpCount()).isEqualTo(LoginRateLimiter.CLEANUP_THRESHOLD + 1);
        // 정리 기준을 넘은 상태에서 새 요청 → 끝난 구간을 모두 지우고 새 IP 만 남는다
        limiter.tryAcquire("new-1");
        assertThat(limiter.trackedIpCount()).isEqualTo(1);
    }

    /** 테스트에서 시간을 앞으로 돌릴 수 있는 시계 */
    private static final class MutableClock extends Clock {
        private Instant now;

        MutableClock(Instant start) {
            this.now = start;
        }

        void advance(Duration duration) {
            now = now.plus(duration);
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }
    }
}
