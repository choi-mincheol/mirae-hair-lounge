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
 * @param sessionIdleTimeout  로그인 세션 유휴 타임아웃 = Redis 세션 TTL (30분, 요청마다 연장 — T01-05)
 * @param cookieSecure        인증 쿠키 Secure 속성 — HTTPS 에서만 전송. 루프백 HTTP 운영이라 false (HTTPS 도입 시 true)
 * @param sessionAbsoluteTimeout 로그인 후 활동과 관계없이 세션이 끝나는 절대 시간 (12시간, T01-05, ISMS A-8)
 * @param maxSessionsPerUser  사용자당 동시 로그인 세션 수 (2 — PC + 노트북, 초과 시 가장 오래된 세션 종료, T01-05, ISMS A-9)
 * @param refreshGracePeriod  Refresh Token 회전 직후 이전 토큰을 "재사용"으로 보지 않는 유예 시간 (10초, T01-05)
 *                            — 여러 탭·동시 요청이 같은 토큰으로 재발급을 시도하는 정상 상황을 탈취로 오인하지 않기 위함
 */
@ConfigurationProperties("mirae.auth")
public record AuthProperties(
        int maxFailedAttempts,
        Duration lockDuration,
        int rateLimitPerMinute,
        Duration rateLimitDelay,
        Duration sessionIdleTimeout,
        boolean cookieSecure,
        Duration sessionAbsoluteTimeout,
        int maxSessionsPerUser,
        Duration refreshGracePeriod) {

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
        requirePositive(sessionAbsoluteTimeout, "session-absolute-timeout");
        if (maxSessionsPerUser < 1) {
            throw new IllegalArgumentException("mirae.auth.max-sessions-per-user 는 1 이상이어야 합니다.");
        }
        if (refreshGracePeriod == null || refreshGracePeriod.isNegative()) {
            throw new IllegalArgumentException("mirae.auth.refresh-grace-period 는 0 이상이어야 합니다.");
        }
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
