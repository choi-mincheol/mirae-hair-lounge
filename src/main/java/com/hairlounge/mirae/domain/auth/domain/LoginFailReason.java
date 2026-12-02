package com.hairlounge.mirae.domain.auth.domain;

/**
 * 로그인 실패 사유. (T01-08 — login_history.fail_reason, DB CHECK 제약과 이름이 같아야 한다)
 *
 * <p>내부 분석용이다. 화면 응답에는 노출하지 않는다 (아이디 존재 여부 등을 알려주지 않기 위해, ISMS A-5).</p>
 */
public enum LoginFailReason {
    /** 아이디 없음 또는 비밀번호 불일치 (구분하지 않음) */
    BAD_CREDENTIALS,
    /** 잠긴 계정 (잠금 중 시도, 또는 잠기는 순간의 ACCOUNT_LOCKED 기록) */
    LOCKED,
    /** 비활성 계정 */
    DISABLED,
    /** IP 당 요청 한도 초과 */
    RATE_LIMITED
}
