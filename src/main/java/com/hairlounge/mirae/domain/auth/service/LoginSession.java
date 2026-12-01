package com.hairlounge.mirae.domain.auth.service;

import java.time.Instant;

/**
 * 로그인 세션 1건 — Redis {@code auth:session:{sid}} 에 저장되는 내용. (T01-03, docs/09-redis-guide.md 3장)
 *
 * @param sessionId        세션 ID (Access Token 의 {@code sid} 클레임)
 * @param userId           사용자 ID
 * @param refreshTokenHash Refresh Token 의 SHA-256 해시 (원문은 저장하지 않음)
 * @param loginAt          최초 로그인 시각 (절대 12시간 제한 계산용, T01-05)
 * @param clientIp         접속 IP
 * @param userAgent        브라우저 정보 (300자까지)
 */
public record LoginSession(
        String sessionId,
        long userId,
        String refreshTokenHash,
        Instant loginAt,
        String clientIp,
        String userAgent) {
}
