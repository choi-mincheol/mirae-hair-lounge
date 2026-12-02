package com.hairlounge.mirae.domain.auth.service;

import com.hairlounge.mirae.domain.user.domain.UserRole;

import java.time.Instant;

/**
 * 로그인 세션 1건 — Redis {@code auth:session:{sid}} 에 저장되는 내용. (T01-03, T01-05 — docs/09-redis-guide.md 3장)
 *
 * <p>역할·이름을 함께 저장하는 이유(T01-05): Access Token 이 만료됐거나 없어도, Refresh Token 만으로
 * DB 를 조회하지 않고 새 Access Token 을 만들 수 있게 하기 위함이다.</p>
 *
 * @param sessionId        세션 ID (Access Token 의 {@code sid} 클레임, Refresh Token 앞부분)
 * @param userId           사용자 ID
 * @param role             역할
 * @param userName         사용자 이름
 * @param refreshTokenHash Refresh Token 의 SHA-256 해시 (원문은 저장하지 않음)
 * @param loginAt          최초 로그인 시각 (절대 12시간 제한 계산용)
 * @param clientIp         접속 IP
 * @param userAgent        브라우저 정보 (300자까지)
 * @param mustChangePassword 비밀번호 변경 필요 (재발급 시 새 토큰에도 유지, T01-06)
 */
public record LoginSession(
        String sessionId,
        long userId,
        UserRole role,
        String userName,
        String refreshTokenHash,
        Instant loginAt,
        String clientIp,
        String userAgent,
        boolean mustChangePassword) {

    /** 비밀번호 변경 필요 없음(false)으로 만든다 — 테스트 등 호환용 */
    public LoginSession(String sessionId, long userId, UserRole role, String userName, String refreshTokenHash,
                        Instant loginAt, String clientIp, String userAgent) {
        this(sessionId, userId, role, userName, refreshTokenHash, loginAt, clientIp, userAgent, false);
    }
}
