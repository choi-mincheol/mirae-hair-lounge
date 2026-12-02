package com.hairlounge.mirae.domain.auth.service;

import com.hairlounge.mirae.domain.user.domain.UserRole;

import java.time.Instant;

/**
 * Redis 에서 읽은 로그인 세션 요약. ({@link SessionStore#find}, T01-05)
 *
 * <p>Refresh Token 해시 등 비교용 값은 담지 않는다 — 비교는 Redis 안(Lua)에서 원자적으로 한다.</p>
 *
 * @param sessionId 세션 ID
 * @param userId    사용자 ID
 * @param role      역할
 * @param userName  사용자 이름
 * @param loginAt   최초 로그인 시각 (절대 시간 제한 판단)
 * @param mustChangePassword 비밀번호 변경 필요 (T01-06)
 */
public record StoredSession(String sessionId, long userId, UserRole role, String userName, Instant loginAt,
                            boolean mustChangePassword) {

    /** 비밀번호 변경 필요 없음(false)으로 만든다 — 테스트 등 호환용 */
    public StoredSession(String sessionId, long userId, UserRole role, String userName, Instant loginAt) {
        this(sessionId, userId, role, userName, loginAt, false);
    }
}
