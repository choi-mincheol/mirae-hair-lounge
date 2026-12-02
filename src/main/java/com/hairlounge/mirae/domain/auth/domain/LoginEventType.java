package com.hairlounge.mirae.domain.auth.domain;

/**
 * 접속기록 이벤트 종류. (T01-08 — login_history.event_type, DB CHECK 제약과 이름이 같아야 한다)
 */
public enum LoginEventType {
    /** 로그인 성공 */
    LOGIN_SUCCESS,
    /** 로그인 실패 — 사유는 {@link LoginFailReason} */
    LOGIN_FAIL,
    /** 연속 실패로 계정이 잠김 (잠기는 그 순간 1건) */
    ACCOUNT_LOCKED,
    /** 로그아웃 */
    LOGOUT,
    /** 이미 사용된 Refresh Token 재사용 탐지 (탈취 의심 → 사용자 전체 세션 종료) */
    TOKEN_REUSE
}
