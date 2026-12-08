package com.hairlounge.mirae.global.audit;

import java.time.OffsetDateTime;
import java.util.Map;

/**
 * 감사 로그 조회 응답 한 줄 — T08-02 (F-SYS-02, 관리자 전용). 수정·삭제 기능은 없다.
 *
 * @param loginId  기록 당시 행위자 아이디 (시스템 작업이면 null)
 * @param userName 행위자의 지금 이름 (없으면 null)
 * @param detail   상세 JSON 객체 — {@code {"target":{…}, "changes":{"항목":{"before","after"}}, …}} (없으면 null).
 *                 기록할 때 개인정보는 마스킹, 비밀번호·해시·토큰은 들어갈 수 없다
 */
public record AuditLogResponse(long auditId, OffsetDateTime createdAt, Long userId, String loginId, String userName,
                               AuditAction action, AuditTargetType targetType, Long targetId, Map<String, Object> detail,
                               String clientIp) {
}
