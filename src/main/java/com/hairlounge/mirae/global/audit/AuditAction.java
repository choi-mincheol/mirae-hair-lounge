package com.hairlounge.mirae.global.audit;

/**
 * 감사 로그 행위 — DB {@code ck_audit_log_action} CHECK 와 같은 이름 (T08-01, 명세: docs/tables/audit_log.md).
 * 값을 더하면 마이그레이션의 CHECK 도 함께 바꾼다 ({@code AuditLogMapperTest} 가 일치를 확인).
 */
public enum AuditAction {
    /** 등록 */
    CREATE,
    /** 수정 (이름·상태 등) */
    UPDATE,
    /** 삭제 */
    DELETE,
    /** 확정 (판매) */
    CONFIRM,
    /** 취소 (판매) */
    CANCEL,
    /** 재고 조정 (T08-01b) */
    ADJUST,
    /** 계정 잠금 해제 (LOCKED → ACTIVE) */
    UNLOCK,
    /** 관리자가 비밀번호 초기화 */
    RESET_PASSWORD,
    /** 역할 변경 */
    CHANGE_ROLE,
    /** 본인 비밀번호 변경 (T08-01 에서 설계서 목록에 추가) */
    CHANGE_PASSWORD,
    /** 개인정보 원문 조회 (거래처 연락처, 거래명세서 대표자명) */
    VIEW_PERSONAL_INFO,
    /** 다운로드 (T09-04) */
    DOWNLOAD,
    /** 보관기간 경과 로그 정리 (F-SYS-04) */
    PURGE_LOG
}
