package com.hairlounge.mirae.domain.user.domain;

/**
 * 사용자 계정 상태. (T01-01, DB: app_user.status CHECK 와 이름이 같아야 한다)
 */
public enum UserStatus {

    /** 정상 — 로그인 가능 */
    ACTIVE,

    /** 잠김 — 로그인 5회 연속 실패로 잠김. locked_until 경과 시 자동 해제, 관리자가 즉시 해제 가능 (ISMS A-4, T01-03) */
    LOCKED,

    /** 비활성 — 퇴사·미사용 계정. 로그인 불가, 물리 삭제 대신 이 상태로 둔다 (ISMS A-12) */
    DISABLED
}
