package com.hairlounge.mirae.domain.user.domain;

/**
 * 사용자 역할. (T01-01, DB: app_user.role CHECK 와 이름이 같아야 한다)
 *
 * <p>권한 매트릭스와 URL·메서드 단위 통제는 T01-04 에서 구현한다. (ISMS A-10 최소 권한)</p>
 */
public enum UserRole {

    /** 관리자 — 사용자 관리, 감사 로그·접속기록 조회, 매입가 등 전체 기능 */
    ADMIN,

    /** 일반 사용자 — 판매·재고·상품·거래처 업무 (관리 기능 제외) */
    USER
}
