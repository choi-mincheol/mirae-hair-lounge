package com.hairlounge.mirae.domain.auth.service;

import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.time.Duration;

/**
 * IP별 로그인 요청 횟수 제한. (T01-03, ISMS W-11 무차별 대입 방어 — docs/09-redis-guide.md 4.1)
 *
 * <p><b>키</b>: {@code auth:login-rate:{ip}} (숫자), <b>TTL</b>: 1분 — 1분 동안 {@code rate-limit-per-minute}(20)회를 넘으면 거부한다.</p>
 *
 * <p>계정 잠금(DB, 계정 단위)과 별개로 IP 단위로 막는다. 계정 잠금만 있으면 공격자가 여러 아이디를 번갈아 시도할 수 있기 때문이다.</p>
 *
 * <p><b>TTL 누락 방지</b>: 먼저 {@code SET key 0 EX 60 NX}(없을 때만 만들기 + TTL)를 하고, 그다음 {@code INCR} 한다.
 * INCR 은 기존 TTL 을 유지하므로, 어느 시점에 장애가 나도 TTL 없는 카운터(= 그 IP 영구 차단)가 생기지 않는다.</p>
 */
@Component
public class LoginRateLimiter {

    /** 카운터 키 접두사 */
    static final String KEY_PREFIX = "auth:login-rate:";

    /** 집계 구간 */
    static final Duration WINDOW = Duration.ofMinutes(1);

    private final StringRedisTemplate redis;
    private final AuthProperties properties;

    public LoginRateLimiter(StringRedisTemplate redis, AuthProperties properties) {
        this.redis = redis;
        this.properties = properties;
    }

    /**
     * 이번 요청을 세고, 허용 범위 안인지 돌려준다.
     *
     * @param clientIp 접속 IP
     * @return 허용이면 true, 1분 한도를 넘었으면 false
     */
    public boolean tryAcquire(String clientIp) {
        String key = KEY_PREFIX + clientIp;
        redis.opsForValue().setIfAbsent(key, "0", WINDOW);
        Long count = redis.opsForValue().increment(key);
        return count != null && count <= properties.rateLimitPerMinute();
    }
}
