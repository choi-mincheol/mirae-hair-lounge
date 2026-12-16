package com.hairlounge.mirae.domain.auth.service;

import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Duration;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

/**
 * IP별 로그인 요청 횟수 제한. (T01-03, ISMS W-11 무차별 대입 방어 — T11-01 에서 Redis 대신 앱 메모리로)
 *
 * <p>IP마다 첫 요청 시각부터 1분 구간을 열고, 그 구간에 {@code rate-limit-per-minute}(20)회를 넘으면 거부한다.
 * 구간이 끝나면 다음 요청부터 새로 센다 (이전 Redis 구현의 "키 + 1분 TTL" 과 같은 규칙).</p>
 *
 * <p>계정 잠금(DB, 계정 단위 5회)과 별개로 IP 단위로 막는다. 계정 잠금만 있으면 공격자가 여러 아이디를 번갈아 시도할 수 있기 때문이다.</p>
 *
 * <p><b>메모리 저장의 한계 (2026-12-16 사용자 승인)</b>: 앱을 재시작하면 숫자가 초기화된다. 앱이 PC 한 대에서 하나만 뜨고,
 * 계정 잠금은 DB 에 남으므로 영향이 작다. 오래된 구간은 표가 커질 때 정리해 메모리가 계속 늘지 않게 한다.</p>
 */
@Component
public class LoginRateLimiter {

    /** 집계 구간 */
    static final Duration WINDOW = Duration.ofMinutes(1);

    /** 이 수를 넘는 IP 가 쌓이면 끝난 구간을 지운다 (루프백 운영이라 실제로는 몇 개뿐) */
    static final int CLEANUP_THRESHOLD = 1_000;

    private final ConcurrentMap<String, Window> windows = new ConcurrentHashMap<>();
    private final AuthProperties properties;
    private final Clock clock;

    public LoginRateLimiter(AuthProperties properties, Clock clock) {
        this.properties = properties;
        this.clock = clock;
    }

    /**
     * 이번 요청을 세고, 허용 범위 안인지 돌려준다.
     *
     * @param clientIp 접속 IP
     * @return 허용이면 true, 1분 한도를 넘었으면 false
     */
    public boolean tryAcquire(String clientIp) {
        long now = clock.millis();
        if (windows.size() > CLEANUP_THRESHOLD) {
            windows.values().removeIf(window -> window.endedAt(now));
        }
        // compute 는 같은 키에 대해 원자적으로 실행된다 — 동시 요청이 같은 횟수를 받는 일이 없다
        Window window = windows.compute(clientIp,
                (ip, current) -> current == null || current.endedAt(now) ? new Window(now, 1) : current.next());
        return window.count() <= properties.rateLimitPerMinute();
    }

    /** 지금 기억하고 있는 IP 수 (정리 동작 확인용 — 테스트) */
    int trackedIpCount() {
        return windows.size();
    }

    /** IP 하나의 집계 구간 — 시작 시각(ms)과 그동안의 요청 수 */
    private record Window(long startedAt, int count) {

        Window next() {
            return new Window(startedAt, count + 1);
        }

        boolean endedAt(long now) {
            return now >= startedAt + WINDOW.toMillis();
        }
    }
}
