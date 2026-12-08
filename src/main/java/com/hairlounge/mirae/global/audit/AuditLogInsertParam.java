package com.hairlounge.mirae.global.audit;

/**
 * 감사 로그 한 줄 저장 값 ({@link AuditLogMapper#insert}). 행위자 아이디(login_id)는 등록 SQL 이 app_user 에서 읽어 스냅샷으로 저장한다.
 *
 * @param userId     행위자 사용자 ID (시스템 작업이면 null)
 * @param action     행위
 * @param targetType 대상 종류
 * @param targetId   대상 ID (없으면 null)
 * @param detail     상세 JSON 객체 문자열 (없으면 null) — 개인정보 마스킹·비밀번호 없음은 {@link AuditChanges} 가 보장
 * @param clientIp   요청 IP (요청 밖이면 null, 45자까지)
 */
public record AuditLogInsertParam(Long userId, AuditAction action, AuditTargetType targetType, Long targetId,
                                  String detail, String clientIp) {
}
