package com.hairlounge.mirae.domain.auth.service;

/**
 * Refresh Token 회전 결과. ({@link SessionStore#rotate}, T01-05 — F-AUTH-03, docs/09-redis-guide.md 4.3)
 */
public enum RotationResult {

    /** 현재 토큰과 일치 → 새 토큰으로 교체함 (이전 토큰은 "이전 해시"로 보관) */
    ROTATED,

    /**
     * 방금 교체된 이전 토큰이지만 유예 시간(10초) 안 → 탈취가 아니라 여러 탭·동시 요청으로 본다.
     * 토큰은 다시 바꾸지 않고 새 Access Token 만 발급한다.
     */
    GRACE,

    /** 이미 교체된 이전 토큰이 유예 시간 뒤에 다시 들어옴 → 탈취로 보고 사용자 전체 세션을 종료한다 */
    REUSED,

    /** 현재·이전 어느 것과도 다름 (위조·오래된 토큰) → 거부 */
    INVALID,

    /** 세션이 없음 (로그아웃·만료·강제 종료) → 거부 */
    NOT_FOUND
}
