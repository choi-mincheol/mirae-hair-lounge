package com.hairlounge.mirae.global.audit;

import java.time.OffsetDateTime;

/**
 * 감사 로그 조회 행 (Mapper 결과) — T08-02. 상세는 JSON 문자열 그대로이며 서비스가 객체로 바꿔 응답한다.
 * 상세는 기록할 때 이미 마스킹·비밀 값 차단을 거친 값이다 ({@link AuditChanges}).
 *
 * @param userName 행위자의 <b>지금</b> 이름 (사용자가 없으면 null — 기록 당시 아이디는 {@code loginId})
 */
public record AuditLogRow(long auditId, OffsetDateTime createdAt, Long userId, String loginId, String userName,
                          AuditAction action, AuditTargetType targetType, Long targetId, String detail, String clientIp) {
}
