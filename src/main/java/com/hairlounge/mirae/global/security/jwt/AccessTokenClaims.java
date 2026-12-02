package com.hairlounge.mirae.global.security.jwt;

import com.hairlounge.mirae.domain.user.domain.UserRole;

import java.time.Duration;
import java.time.Instant;

/**
 * 검증을 통과한 Access Token 의 내용. ({@link JwtProvider#parse}, T01-02 — 클레임 설계: docs/02-architecture.md 4.2)
 *
 * @param userId    사용자 ID ({@code sub})
 * @param role      역할 ({@code role})
 * @param sessionId 로그인 세션 ID ({@code sid}) — Redis 세션 {@code auth:session:{sid}} 와 연결 (T01-05)
 * @param userName  사용자 이름 ({@code name}) — 화면 상단 표시용 (T01-04)
 * @param tokenId   토큰 고유 ID ({@code jti}) — 로그아웃 블랙리스트 {@code auth:blacklist:{jti}} 키 (T01-05)
 * @param issuedAt  발급 시각 ({@code iat})
 * @param expiresAt 만료 시각 ({@code exp})
 * @param mustChangePassword 비밀번호 변경 필요 여부 ({@code pwc}, T01-06)
 */
public record AccessTokenClaims(
        long userId,
        UserRole role,
        String sessionId,
        String userName,
        String tokenId,
        Instant issuedAt,
        Instant expiresAt,
        boolean mustChangePassword) {

    /** 비밀번호 변경 필요 여부 없이 만든다 (false) — T01-06 이전 호출부·테스트 호환용 */
    public AccessTokenClaims(long userId, UserRole role, String sessionId, String userName, String tokenId,
                             Instant issuedAt, Instant expiresAt) {
        this(userId, role, sessionId, userName, tokenId, issuedAt, expiresAt, false);
    }

    /**
     * 기준 시각부터 만료까지 남은 시간. (이미 지났으면 0)
     * 로그아웃 시 블랙리스트 TTL 을 "토큰 남은 시간"으로 걸 때 쓴다. (docs/09-redis-guide.md 4.4)
     */
    public Duration remainingValidity(Instant now) {
        Duration remaining = Duration.between(now, expiresAt);
        return remaining.isNegative() ? Duration.ZERO : remaining;
    }
}
