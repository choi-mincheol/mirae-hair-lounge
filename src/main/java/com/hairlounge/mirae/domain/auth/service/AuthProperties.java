package com.hairlounge.mirae.domain.auth.service;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;

/**
 * 로그인·세션 정책 설정 ({@code mirae.auth.*}). (T01-03, 설계: docs/menus/M01-auth.md F-AUTH-01·02, ISMS A-4·A-8·W-11)
 *
 * @param maxFailedAttempts   연속 실패 허용 횟수 — 이 횟수에 도달하면 잠근다 (5)
 * @param lockDuration        잠금 시간 (30분)
 * @param rateLimitPerMinute  IP당 1분 동안 허용하는 로그인 요청 수 (20) — 무차별 대입 방어
 * @param rateLimitDelay      요청 제한에 걸렸을 때 응답을 늦추는 시간 (1초) — 자동화 공격 속도 저하. 테스트는 0
 * @param sessionIdleTimeout  로그인 세션 유휴 타임아웃 = Redis 세션 TTL (30분)
 * @param cookieSecure        인증 쿠키 Secure 속성 — HTTPS 에서만 전송. 루프백 HTTP 운영이라 false (HTTPS 도입 시 true)
 */
@ConfigurationProperties("mirae.auth")
public record AuthProperties(
        int maxFailedAttempts,
        Duration lockDuration,
        int rateLimitPerMinute,
        Duration rateLimitDelay,
        Duration sessionIdleTimeout,
        boolean cookieSecure) {

    /** 설정 값 검증 — 잘못되면 기동 실패 */
    public AuthProperties {
        if (maxFailedAttempts < 1) {
            throw new IllegalArgumentException("mirae.auth.max-failed-attempts 는 1 이상이어야 합니다.");
        }
        if (rateLimitPerMinute < 1) {
            throw new IllegalArgumentException("mirae.auth.rate-limit-per-minute 는 1 이상이어야 합니다.");
        }
        requirePositive(lockDuration, "lock-duration");
        requirePositive(sessionIdleTimeout, "session-idle-timeout");
        if (rateLimitDelay == null || rateLimitDelay.isNegative()) {
            throw new IllegalArgumentException("mirae.auth.rate-limit-delay 는 0 이상이어야 합니다.");
        }
    }

    private static void requirePositive(Duration duration, String name) {
        if (duration == null || duration.isZero() || duration.isNegative()) {
            throw new IllegalArgumentException("mirae.auth." + name + " 는 0보다 커야 합니다.");
        }
    }
}
